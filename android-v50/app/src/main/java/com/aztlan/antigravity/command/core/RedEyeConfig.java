package com.aztlan.antigravity.command.core;

/**
 * RED EYE configuration (V1.1) — the ONE place tunable values and the AI
 * provider/model selection live. Secrets NEVER live in config.
 *
 * AI decision (Mar, 2026-10-29): start with Gemini, model
 * "Gemini 3.5 Flash Lite". If the Google AI SDK cannot resolve the model ID
 * below at integration time, STOP and report it — never silently substitute
 * another model.
 */
public final class RedEyeConfig {

    // Protocol / fleet timing
    public long messageTtlMillis = 60_000;
    public long staleThresholdMillis = 30_000;
    public long heartbeatIntervalMillis = 5_000;
    public long heartbeatTimeoutMillis = 15_000;
    public int maxRetries = 2;
    public long retryBackoffMillis = 1_000;

    // AI provider selection (the brain is replaceable; see ai/AIProvider)
    public String aiProvider = DEFAULT_AI_PROVIDER;
    public String aiModelDisplayName = DEFAULT_AI_MODEL_DISPLAY_NAME;
    public String aiModelId = DEFAULT_AI_MODEL_ID;

    public static final String DEFAULT_AI_PROVIDER = "GEMINI";
    public static final String DEFAULT_AI_MODEL_DISPLAY_NAME = "Gemini 3.5 Flash Lite";
    public static final String DEFAULT_AI_MODEL_ID = "gemini-3.5-flash-lite";

    public static RedEyeConfig developmentDefaults() { return new RedEyeConfig(); }

    public static RedEyeConfig simulationDefaults() {
        RedEyeConfig c = new RedEyeConfig();
        c.heartbeatIntervalMillis = 2_000;
        c.heartbeatTimeoutMillis = 6_000;
        return c;
    }
}
