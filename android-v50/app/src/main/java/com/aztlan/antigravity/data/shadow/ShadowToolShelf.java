package com.aztlan.antigravity.data.shadow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Shadow's tool shelf (EthelRedAi v41): the ELM dispatcher's
 * second shelf — the tools that belong to the Shadow's Tepeu body
 * (geometry, the books, the library), declared in the same native
 * Function Gemma format as her flight shelf, so one dispatcher can
 * propose from both.
 *
 * THE DISCIPLINE IS V40'S, UNCHANGED: the brain PROPOSES, a gate
 * DISPOSES. Shadow tools are disposed by ShadowToolGate inside the
 * :shadow process, and every one of them is a thinking/building
 * tool — NONE of them actuates anything. A flight action proposed
 * against this shelf is not a shadow tool at all: the gate forwards
 * it back toward the main process's flight gate, which is the only
 * place flight proposals are ever disposed.
 *
 * Pure Java: JVM-unit-testable.
 */
public final class ShadowToolShelf {

    private ShadowToolShelf() { }

    public static final class Tool {
        public final String id;
        public final String capability;
        /** Argument names the declaration carries (may be empty). */
        public final String[] argNames;
        /** One-line argument hints, parallel to argNames. */
        public final String[] argHints;

        Tool(String id, String capability, String[] argNames, String[] argHints) {
            this.id = id;
            this.capability = capability;
            this.argNames = argNames;
            this.argHints = argHints;
        }
    }

    private static final List<Tool> TOOLS = new ArrayList<>();
    private static final Map<String, String> ALIASES = new LinkedHashMap<>();

    static {
        TOOLS.add(new Tool("shadow_build_environment",
                "Build the Shadow's environment geometry (terrain, the two bubbles, the string) "
                        + "from the twin's current snapshot and keep the built model on the shelf.",
                new String[]{}, new String[]{}));
        TOOLS.add(new Tool("shadow_check_bubbles",
                "Report the environment as the Shadow currently holds it: terrain, the bubbles' "
                        + "shared volume (the sweet spot), the string, and any safe-volume subtraction.",
                new String[]{}, new String[]{}));
        TOOLS.add(new Tool("shadow_build_shape",
                "Build a named shape or composite (sphere, cube, rocket, …) with the Shadow's "
                        + "geometry engine, render it, and shelve it through the self-check gates.",
                new String[]{"name", "height_mm"},
                new String[]{"The shape or build name.", "Target height in millimetres (default 40)."}));
        TOOLS.add(new Tool("shadow_define_word",
                "Look a word up in the Shadow's books: the bundled dictionary/thesaurus, what she "
                        + "has learned, and any verified model she holds of it.",
                new String[]{"word"}, new String[]{"The word to define."}));
        TOOLS.add(new Tool("shadow_save_to_library",
                "The Save to Library press: offer the Shadow's last greenlit build to her "
                        + "knowledge-base library, where her curation keeps it only if it earns the place.",
                new String[]{}, new String[]{}));
        TOOLS.add(new Tool("shadow_library_status",
                "Report the Shadow's library: bundled words, learned words, shelved projects, "
                        + "and verified models, as separate counts.",
                new String[]{}, new String[]{}));
        TOOLS.add(new Tool("shadow_self_check",
                "Run the Shadow's self-check: the integrity read-back over her learned book, "
                        + "her project shelf index, and her verified-models index.",
                new String[]{}, new String[]{}));

        alias("build_environment", "shadow_build_environment");
        alias("environment", "shadow_build_environment");
        alias("check_bubbles", "shadow_check_bubbles");
        alias("bubbles", "shadow_check_bubbles");
        alias("environment_report", "shadow_check_bubbles");
        alias("build_shape", "shadow_build_shape");
        alias("make_shape", "shadow_build_shape");
        alias("define_word", "shadow_define_word");
        alias("define", "shadow_define_word");
        alias("look_up_word", "shadow_define_word");
        alias("library_lookup", "shadow_define_word");
        alias("save_to_library", "shadow_save_to_library");
        alias("library_status", "shadow_library_status");
        alias("self_check", "shadow_self_check");
    }

    private static void alias(String alias, String toolId) {
        ALIASES.put(alias, toolId);
    }

    public static List<Tool> tools() {
        return new ArrayList<>(TOOLS);
    }

    public static Tool tool(String id) {
        if (id == null) return null;
        for (Tool tool : TOOLS) {
            if (tool.id.equals(id)) return tool;
        }
        return null;
    }

    /** Normalizes a raw emitted name the same way her flight bridge does: trim, lowercase, spaces/dashes to underscores. */
    public static String normalizeName(String name) {
        if (name == null) return "";
        return name.trim().toLowerCase(java.util.Locale.US)
                .replace('-', '_').replace(' ', '_');
    }

    /** The shadow tool id a raw emitted name names (directly or by alias), or null. */
    public static String resolve(String rawName) {
        String normalized = normalizeName(rawName);
        if (normalized.isEmpty()) return null;
        if (tool(normalized) != null) return normalized;
        return ALIASES.get(normalized);
    }

    public static boolean isShadowTool(String rawName) {
        return resolve(rawName) != null;
    }

    // --- the prompt side ------------------------------------------------

    /**
     * The shadow shelf as native Function Gemma declarations — the
     * same token format as the flight shelf, appended after it in
     * the dispatcher's prompt when the Shadow doll is bound.
     */
    public static String buildNativeDeclarationPrompt() {
        StringBuilder out = new StringBuilder();
        out.append("--- The Shadow's functions (thinking and building only; they never move the drone) ---\n");
        for (Tool tool : TOOLS) {
            out.append("<start_function_declaration>\n");
            out.append(declarationJson(tool)).append('\n');
            out.append("<end_function_declaration>\n");
        }
        return out.toString();
    }

    /**
     * The shadow shelf in the COMPACT plain form (v46) — the same
     * one-line-per-tool shape as the flight shelf's
     * buildFunctionPrompt: snake_case name + argument hints + a
     * one-line capability. This is the form the dispatcher prompt
     * carries since v46: the native JSON declarations of BOTH
     * shelves together measured ≈6,300 chars — over the bundled
     * dispatcher's whole 1,024-token purse — so every ELM
     * dispatch died in the engine (Mar's film, 2026-12-06). The
     * compact shelves plus the flight contract fit the purse with
     * the reply's room to spare (PromptBudget's bench pin).
     */
    public static String buildFunctionPrompt() {
        StringBuilder out = new StringBuilder();
        out.append("--- The Shadow's functions (thinking and building only; they never move the drone) ---\n");
        for (Tool tool : TOOLS) {
            out.append("- ").append(tool.id);
            if (tool.argNames.length > 0) {
                out.append('(');
                for (int i = 0; i < tool.argNames.length; i++) {
                    if (i > 0) out.append(", ");
                    out.append(tool.argNames[i]);
                }
                out.append(')');
            }
            out.append(" — ").append(tool.capability).append('\n');
        }
        return out.toString();
    }

    /**
     * The shadow shelf as a bare CALL LIST (v46): one line per
     * tool — name + argument names, no capability prose. The
     * form BrainPrompts' dispatcher prompt carries, for the same
     * purse reason as the flight shelf's buildCallListPrompt:
     * the dispatcher's whole budget is 1,024 tokens and the
     * flight contract rides beside the shelves.
     */
    public static String buildCallListPrompt() {
        StringBuilder out = new StringBuilder();
        out.append("--- The Shadow's functions (thinking/building only; never move the drone) ---\n");
        for (Tool tool : TOOLS) {
            out.append("- ").append(tool.id);
            if (tool.argNames.length > 0) {
                out.append('(');
                for (int i = 0; i < tool.argNames.length; i++) {
                    if (i > 0) out.append(", ");
                    out.append(tool.argNames[i]);
                }
                out.append(')');
            }
            out.append('\n');
        }
        return out.toString();
    }

    static String declarationJson(Tool tool) {
        StringBuilder out = new StringBuilder();
        out.append("{\"name\":\"").append(tool.id).append("\",");
        out.append("\"description\":\"").append(escapeJson(tool.capability)).append("\",");
        out.append("\"parameters\":{\"type\":\"OBJECT\",\"properties\":{");
        for (int i = 0; i < tool.argNames.length; i++) {
            if (i > 0) out.append(',');
            out.append('"').append(tool.argNames[i]).append("\":{\"type\":\"STRING\",\"description\":\"")
                    .append(escapeJson(tool.argHints[i])).append("\"}");
        }
        out.append('}');
        if (tool.argNames.length > 0) {
            out.append(",\"required\":[");
            for (int i = 0; i < tool.argNames.length; i++) {
                if (i > 0) out.append(',');
                out.append('"').append(tool.argNames[i]).append('"');
            }
            out.append(']');
        }
        out.append("}}");
        return out.toString();
    }

    static String escapeJson(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        return out.toString();
    }
}
