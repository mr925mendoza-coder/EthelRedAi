package com.aztlan.antigravity.data.brain;

import android.content.Context;

import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Content;
import com.google.ai.edge.litertlm.Conversation;
import com.google.ai.edge.litertlm.ConversationConfig;
import com.google.ai.edge.litertlm.Engine;
import com.google.ai.edge.litertlm.EngineConfig;
import com.google.ai.edge.litertlm.Message;

import java.io.File;
import java.util.Collections;

/**
 * The LiteRT-LM brain (EthelRedAi v40): a .litertlm model — above
 * all the BUNDLED MobileActions-270M Function Gemma — running
 * entirely on the phone through Google's LiteRT-LM engine. This is
 * ELM's DISPATCHER: it turns the pilot's words into function calls
 * onto her flight tool shelf (FlightToolShelf). No Gemini key, no
 * network, no cloud.
 *
 * Ported VERBATIM IN SHAPE from Tepeu 3D v12.8–v12.13
 * (LiteRtLmBrain), where the same wrapper is field-proven on Mar's
 * phone — including the two properties below, which are load-bearing:
 *
 * WHY THIS FILE IS JAVA (do not convert it to Kotlin): the
 * LiteRT-LM 0.19.1 classes carry Kotlin 2.4 metadata, which this
 * tree's Kotlin 1.9.22 compiler cannot read. javac does not read
 * Kotlin metadata at all, so a Java wrapper compiles cleanly
 * against the same artifact — exactly how Tepeu's build does it.
 *
 * ISOLATION RULE (kept from Tepeu): this is the ONLY file in the
 * app that references LiteRT-LM (com.google.ai.edge.litertlm). If
 * a build ever rejects that dependency, deleting this file plus
 * the single provider-construction branch in BrainRoute leaves
 * the rest of the app intact — the MediaPipe .task talker and the
 * deterministic local flows still run everything.
 *
 * API AUDIT (standing law: the real artifact, never stubs): every
 * call below was audited with javap against the REAL published
 * AAR — com.google.ai.edge.litertlm:litertlm-android:0.19.1 from
 * Google Maven (classes.jar inspected 2026-12-05 for Tepeu, and
 * re-checked 2026-12-06 for this port):
 *   - EngineConfig(String modelPath, Backend backend, ...) with
 *     trailing defaults; new Backend.CPU()
 *   - new Engine(EngineConfig); engine.initialize() (blocking);
 *     engine.createConversation(ConversationConfig); engine.close()
 *   - ConversationConfig(Contents, List, List, SamplerConfig)
 *     bridge constructor — only the two lists are null-checked in
 *     its bytecode
 *   - conversation.sendMessage(String) -> Message (synchronous)
 *   - message.getContents().getContents() -> List<Content>;
 *     Content.Text.getText()
 *
 * VERSION PIN: 0.19.1, not the newer 0.20.1 — 0.20.1's classes are
 * Java 25 bytecode (major 69), unreadable by this tree's Gradle
 * 8.2 / AGP 8.2 toolchain; 0.19.1 is Java 21 bytecode (major 65).
 * THE BUILD MUST RUN ON JDK 21 (e.g. current Android Studio's
 * embedded JBR 21); on JDK 17 the build fails reading this
 * dependency's classes — that is the JDK, not the code.
 *
 * ENGINE DEFAULTS (from Mar's own Google AI Edge Gallery
 * configuration of this exact model — his field screenshots,
 * 2026-12-05): max tokens 1024, CPU accelerator.
 *
 * SAMPLER: a NULL SamplerConfig — the engine uses its OWN defaults
 * (Tepeu v12.13: the hand-set SamplerConfig(64, 0.95, 0.0, 0) was
 * an unforced risk on the native path and was removed; the audited
 * 0.19.1 constructor passes the sampler argument straight through
 * with no null check, and null is the library's own default).
 *
 * CRASH CONTAINMENT (Tepeu v12.13, ported whole): every generation
 * is wrapped in BrainGuard — unavailable while the dead-man switch
 * is latched, beginAttempt before the native call, endAttempt when
 * the attempt ends with the process alive. A native death leaves
 * the marker at "attempting" and the next launch turns this brain
 * OFF instead of walking into the same crash again.
 *
 * A fresh Conversation is created per generate() call and closed
 * after, so the wrapper is stateless: the fully composed prompt
 * (tool declarations + the pilot's words) is the whole input. The
 * Engine itself is created once and kept — model load is the
 * expensive part. A load failure is recorded (below) so "brain
 * status" can quote it verbatim.
 */
public final class LiteRtLmBrain implements ElmBrain {

    /** Engine sizing from Mar's Gallery field config (see class doc). */
    public static final int MAX_TOKENS = 1024;

    /**
     * v46: the token budget DECLARED by a model file's name. The
     * KV-cache length is baked into a .litertlm at conversion time
     * and carried in the file name as "ekvNNNN" (the bundled
     * dispatcher is ekv1024 — a 1,024-token purse, input + reply).
     * A future re-converted file (ekv4096, converted on the ARM
     * bench) declares its own bigger purse the same way, and this
     * wrapper reads it from the name instead of assuming 1024. A
     * name with no ekv marker gets the field-proven default,
     * MAX_TOKENS. Pure and static so the bench can pin it.
     */
    public static int tokenBudgetFor(File file) {
        // The parse rule lives in PromptBudget (one home, and the
        // bench can pin it there — this class is JDK 21 bytecode
        // and cannot load on the bench's JDK 17 test JVM).
        return PromptBudget.INSTANCE.budgetDeclaredBy(
            file == null ? null : file.getName());
    }

    /** Last load/run failure, recorded for "brain status". */
    private static volatile String lastLoadError;

    private static volatile String lastLoadErrorPath;

    private final Context appContext;
    private final File modelFile;

    private Engine engine;
    private volatile boolean initFailed;

    public LiteRtLmBrain(Context context, File modelFile) {
        this.appContext = context != null ? context.getApplicationContext() : null;
        this.modelFile = modelFile;
    }

    /** The dispatcher config line brain status prints. */
    public static String configLine() {
        return configLine(null);
    }

    /** The same line, sized by the loaded file's declared budget (v46). */
    public static String configLine(File file) {
        return "engine-default sampler (no hand-set sampler — the engine's own "
            + "defaults), max tokens " + tokenBudgetFor(file) + ", CPU backend";
    }

    /** The recorded load error for this exact file, or null when none. */
    public static String lastLoadErrorFor(File file) {
        if (file == null || lastLoadErrorPath == null) return null;
        return file.getAbsolutePath().equals(lastLoadErrorPath) ? lastLoadError : null;
    }

    /** The report label for a model file: "Local LLM (<file name>)". */
    public static String labelFor(File file) {
        return file == null
            ? "ELM dispatcher (on-device LLM)"
            : "Local LLM (" + file.getName() + ")";
    }

    /** The dead-man switch tag for this brain's attempts. */
    private String guardTag() {
        return "LiteRT-LM (" + (modelFile != null ? modelFile.getName() : "no model file") + ")";
    }

    @Override
    public String id() {
        return ElmRouter.PROVIDER_DISPATCHER;
    }

    @Override
    public String label() {
        return labelFor(modelFile);
    }

    @Override
    public boolean isAvailable() {
        // Cheap stat only — the engine loads lazily on first use.
        // The dead-man switch also gates here: while it is latched,
        // this brain reports unavailable and the caller states why.
        return appContext != null && modelFile != null
            && modelFile.isFile() && modelFile.length() > 0 && !initFailed
            && !BrainGuard.INSTANCE.isDisabled();
    }

    /** The engine, created once (model load is the expensive part). */
    private synchronized Engine ensureEngine() {
        if (engine == null) {
            EngineConfig config = new EngineConfig(
                modelFile.getAbsolutePath(), new Backend.CPU(),
                null, null, tokenBudgetFor(modelFile));
            engine = new Engine(config);
            engine.initialize();
        }
        return engine;
    }

    /**
     * A conversation on the ENGINE'S OWN sampler defaults: a null
     * SamplerConfig — accepted by the audited 0.19.1 constructor
     * with no null check on that parameter (see the class doc).
     */
    private ConversationConfig conversationConfig() {
        return new ConversationConfig(
            null, Collections.emptyList(), Collections.emptyList(), null);
    }

    @Override
    public synchronized String generate(String prompt) {
        if (!isAvailable()) return "";
        // Dead-man switch: the marker goes to ATTEMPTING before the
        // native call and back to OK when the attempt ends with the
        // process alive. A native death leaves it at ATTEMPTING; the
        // next launch turns this brain off.
        if (!BrainGuard.INSTANCE.beginAttempt(guardTag())) return "";
        Conversation conversation = null;
        try {
            conversation = ensureEngine().createConversation(conversationConfig());
            Message response = conversation.sendMessage(prompt);
            String text = extractText(response);
            BrainGuard.INSTANCE.endAttempt(guardTag());
            return text;
        } catch (Throwable error) {
            BrainGuard.INSTANCE.endAttempt(guardTag());
            // A model that fails to load or run must not take the job
            // down with it: mark unavailable and let the caller fall
            // through. The error itself is kept — "brain status"
            // quotes it verbatim.
            initFailed = true;
            lastLoadError = error.getMessage() != null ? error.getMessage() : error.toString();
            lastLoadErrorPath = modelFile != null ? modelFile.getAbsolutePath() : null;
            try {
                if (engine != null) engine.close();
            } catch (Throwable ignored) {
            }
            engine = null;
            // ElmBrain (Kotlin) declares no checked exceptions:
            // the failure rides out as a RuntimeException whose
            // message is the recorded load error above.
            throw new RuntimeException(lastLoadError, error);
        } finally {
            try {
                if (conversation != null) conversation.close();
            } catch (Throwable ignored) {
            }
        }
    }

    /** The model's reply text: every Content.Text part, in order. */
    private String extractText(Message response) {
        if (response == null || response.getContents() == null) return "";
        StringBuilder out = new StringBuilder();
        for (Content content : response.getContents().getContents()) {
            if (content instanceof Content.Text) {
                String text = ((Content.Text) content).getText();
                if (text != null) out.append(text);
            }
        }
        return out.toString().trim();
    }
}
