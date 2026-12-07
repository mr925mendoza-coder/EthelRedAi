# EthelRedAi v40 — the ELM / EGM brains (in-tree notes)

Mar's order, 2026-12-06: the same native AI that Tepeu 3D proved on his phone (v12.13, Manus-built, verified 2026-12-06 — cube / sphere / pyramid / airplane, fully offline) moves into Ethel Red AI. Everybody already in Ethel keeps their job — two extra players join, nobody is replaced. v39 stays the flying build until Mar accepts v40; v40 supersedes nothing.

## The two brains bundled

Both model files ship inside the app (`app/src/main/assets/brain/`), are extracted to her brain folder (`filesDir/brain/`) on first run by `BundledBrainExtractor`, and are pinned by name + size + SHA-256 in `data/brain/BundledBrainModel.kt`:

- **Dispatcher** — MobileActions-270M (Function Gemma, fine-tuned for function calling), `mobile_actions_q8_ekv1024.litertlm`, 288,964,608 B, SHA-256 `33e295cbd996b419bb1de8f3f85c5b6b01ee058a2c89bdb2173cf3e6ff4ce9d0`. Runs on LiteRT-LM (`com.google.ai.edge.litertlm:litertlm-android:0.19.1`, pinned — see the JDK 21 note in the update sheet). Turns the pilot's words into function calls onto her flight tool shelf.
- **Talker** — Gemma 3 270M IT (q8), `gemma3-270m-it-q8.task`, 303,950,933 B, SHA-256 `0f7147f1c22eaf758b819bbf7841793e4c90096c9352cde7fbe5c631f2265ef5`. Runs on MediaPipe LLM Inference (`com.google.mediapipe:tasks-genai:0.10.14`, the version she already carries for vision). Takes the Talker's open-conversation chair in ELM mode.

The 270M class is the ceiling for Mar's A14 (his field verdict, 2026-12-05): the Gemma 3 1B talker crashed his phone. Never bundle a 1B-class model here.

## The toggle law (ELM / EGM)

The toggle lives in **SETTINGS → AGENT** (her one settings home — no new screens, no new pills), beside flight mode, effective at once. The active mode also shows in the dashboard's opening chat lines. Names are Ethel's own (Mar, 2026-12-06 10:47 PST):

- **ELM = EthelRedAi Local Model** — the two bundled local brains. Gemini is NEVER in ELM's candidate list — not with a key saved, not with the network up.
- **EGM = EthelRedAi Gemini Model** — Gemini 3.5 Flash Lite only, through the existing BrainPlug door. Unreachable (no key, no network) = an explicit UNAVAILABLE statement. A local brain is never silently substituted.

The law is implemented in `data/brain/ElmBrain.kt` (`ElmRouter.providerIdsForMode` is the pure decision; `BrainRoute` is the glue at the dashboard's one BrainPlug call site) and pinned by `ElmModeLawTest`. Mode persistence: `AiPreferenceRepository.getBrainMode/setBrainMode` (default ELM), in her existing encrypted prefs.

Deterministic words, answered locally in BOTH modes, never routed to a brain: **"brain status"** (the full report — mode, both models, guard state, EGM reachability; wording in `BrainStatusReport`) and **"reset brain"** (re-enables the local brains after a crash-guard latch).

## Teach her to fly: the tool shelf + the gate

`data/brain/FlightToolShelf.kt` exposes her EXISTING spoken-command repertoire as function-calling tools for the dispatcher, in Function Gemma's native declaration format: the 7 bridge commands (BridgeProtocol.COMMANDS), the 7 movement pulses BridgeWords already flies (same stick vectors), a generic `move_sticks`, and the 2 mode switches (BridgeProtocol.MODES) — 17 tools. `FlightToolShelfCoverageTest` pins the shelf against BridgeProtocol and the BridgeWords vectors so they can never drift apart silently.

**The brain PROPOSES, the existing gate DISPOSES** (her architecture's own law):

1. `FunctionCallBridge` parses the dispatcher's output into calls (a call is a proposal; an unknown tool resolves to null and is refused in words).
2. `FlightToolGate` (pure) validates a call into a decision — only BridgeProtocol vocabulary can come out; sticks clamped to the wire's own range; pulse duration capped at 3000 ms; **EMERGENCY only when the pilot's own words were an explicit emergency ask**.
3. `data/bridge/FlightToolExec.kt` is the ONLY place a decision becomes motion, and it adds no new actuation path: commands/pulses go through `GeminiBrain.execute` (the existing brain-action executor — Bluetooth BridgeClient when linked out, BridgeApply when not), modes through BridgeClient.sendMode / BridgeApply.mode. Every existing protection is untouched: the ear listens on every phone, the gate sits at the apply step, only a phone set to A applies, agent sticks expire in 800 ms, the pilot's fresh sticks refuse agent writes, the floors hold.

The deterministic door (MissionParser → GeminiIntentParser → FollowMe → DroneCamera → DroneTwin → TwinPilot → calibration → screen control → vision) still runs FIRST in `MasterDashboardActivity.sendCommand`, unchanged: a command it can execute never waits on any brain, in either mode. BrainRoute sits only where BrainPlug sat. FollowMe identification stays LOCAL (tap + on-phone matcher) — no brain identification step exists.

## Crash containment (ported whole from Tepeu v12.13)

- **Decoupled generation**: command execution never waits on a brain (above); ELM narration comes after the dispatch pass or not at all.
- **Dead-man switch** (`data/brain/BrainGuard.kt`): a marker (`brain_attempt.json`) goes to ATTEMPTING before any native generation and back to OK when the attempt ends with the process alive. ATTEMPTING at launch = the process died mid-generation → the local brains are DISABLED for that launch, with the reason stated in the launch chat lines and in brain status, until the pilot says **"reset brain"**. EGM is unaffected.
- **Crash log**: her existing Java-crash black box (CrashCatcher, `last_crash.txt`, shown on launch) keeps its job untouched; brain status quotes its newest entry's headline. The guard covers the half a Java handler can never see — the native death.
- **Safe sampler defaults**: the LiteRT-LM conversation passes a NULL SamplerConfig (the engine's own defaults — Tepeu v12.13 removed the hand-set sampler as an unforced risk); max tokens 1024, CPU backend, from Mar's own Gallery field config of this model.
- `ElmRuntime.init` (called from `EthelRedApplication.onCreate` right after `CrashCatcher.install`) attaches the guard, runs the launch check, and kicks off model extraction.

## Files

New (all under `app/src/main/java/com/aztlan/antigravity/`): `data/brain/` — ElmBrain.kt, BrainRoute.kt, BrainGuard.kt, BrainModelDiscovery.kt, BrainStatusReport.kt, BundledBrainModel.kt, BundledBrainExtractor.kt, ElmRuntime.kt, FlightToolShelf.kt, FlightToolGate.kt, FunctionCallBridge.kt, LiteRtLmBrain.java, MediaPipeTalkerBrain.kt; `data/bridge/FlightToolExec.kt`. New tests: `app/src/test/java/com/aztlan/antigravity/data/brain/` (7 files, 68 tests).

Changed: `app/build.gradle.kts` (v40 identity + the two dependencies + noCompress), `app/proguard-rules.pro` (LiteRT-LM keeps), `CrashCatcher.kt` (one init line), `data/security/AiPreferenceRepository.kt` (brain-mode persistence), `ui/dashboard/AgentSelectionDialog.kt` (the ELM/EGM toggle + status in AGENT), `ui/dashboard/MasterDashboardActivity.kt` (brain housekeeping words, the BrainRoute call at the one BrainPlug site, the launch mode line). Nothing else — every other v39 file is byte-identical, her existing tests included.

**Why LiteRtLmBrain is Java**: LiteRT-LM 0.19.1's classes carry Kotlin 2.4 metadata, which this tree's Kotlin 1.9.22 compiler cannot read; javac doesn't read Kotlin metadata, so the Java wrapper compiles against the same artifact — the same arrangement Tepeu's build uses. It is also the ONLY file that references LiteRT-LM (isolation rule): delete it plus BrainRoute's one construction branch and the rest of the app is intact.
