package com.aztlan.antigravity.data.bridge


/**
 * EthelRedAi 0.1.34 — THE BRAIN WIRE (ported from Bee; Mar's circuit).
 *
 * The brain is Gemini itself, reached by API key from whichever phone
 * is playing the ladder. This class thinks nothing — it carries words
 * up and the answer back down. The brain's contract: one short spoken
 * sentence; if the commander asked for an action, exactly one final
 * ACT line — ACT:{"cmd":"takeoff"} or
 * ACT:{"lr":0,"fb":30,"ud":0,"yaw":0,"ms":1500}.
 * [parseReply] reads that contract; it is pure string work, bench 8/8.
 *
 * Endpoint and model mirror the family's own GeminiCoreClient
 * (generativelanguage v1beta, ?key=, gemini-3.5-flash-lite).
 */
object GeminiBrain {

    // v44: the endpoint, model and system line moved into the
    // :brain doll with the call itself — GeminiGeneration
    // .BRIDGE_SYSTEM carries this wire's exact system wording,
    // and generateBridgeAsk builds the exact payload shape this
    // class used to build. What remains here is the contract:
    // parseReply + execute (disposal, through the bridge gates).

    data class Parsed(
        val say: String,
        val cmd: String? = null,
        val lr: Int = 0, val fb: Int = 0, val ud: Int = 0, val yaw: Int = 0,
        val ms: Long = 0
    )

    /** Pure: split a brain reply into what she says and what she does. */
    fun parseReply(reply: String): Parsed {
        val lines = reply.lines()
        val actLine = lines.lastOrNull { it.trim().startsWith("ACT:") }
        val say = lines.filter { !it.trim().startsWith("ACT:") }.joinToString(" ").trim()
            .ifBlank { "…" }
        if (actLine == null) return Parsed(say = say)
        val body = actLine.substringAfter("ACT:")
        fun str(name: String): String? =
            Regex("\"" + name + "\"\\s*:\\s*\"(\\w+)\"").find(body)?.groupValues?.get(1)
        fun num(name: String): Int =
            Regex("\"" + name + "\"\\s*:\\s*(-?\\d+)").find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val cmd = str("cmd")
        val ms = num("ms").toLong().coerceIn(0, 3000)
        return Parsed(
            say = say, cmd = cmd,
            lr = num("lr").coerceIn(-100, 100), fb = num("fb").coerceIn(-100, 100),
            ud = num("ud").coerceIn(-100, 100), yaw = num("yaw").coerceIn(-100, 100),
            ms = if (ms > 0) ms else if (cmd == null) 1500 else 0
        )
    }

    /**
     * Carry out a parsed action. If this phone is linked OUT to the
     * flight phone, the action crosses the Bluetooth. Otherwise it
     * enters THIS phone's agent door through BridgeApply — the same
     * floors either way.
     */
    fun execute(p: Parsed): String {
        if (p.cmd != null) {
            return if (BridgeClient.connected) {
                if (BridgeClient.sendCommand(p.cmd)) "brain action sent over Bluetooth: ${p.cmd}"
                else "brain action FAILED to send: ${p.cmd}"
            } else {
                BridgeApply.command(p.cmd)
                "brain action applied on this phone: ${p.cmd}"
            }
        }
        if (p.lr != 0 || p.fb != 0 || p.ud != 0 || p.yaw != 0) {
            if (BridgeClient.connected) {
                BridgeClient.pulse(p.lr, p.fb, p.ud, p.yaw, p.ms)
            } else {
                Thread {
                    BridgeApply.sticks(p.lr, p.fb, p.ud, p.yaw)
                    try { Thread.sleep(p.ms.coerceIn(100, 3000)) } catch (_: InterruptedException) {}
                    BridgeApply.hover()
                }.apply { isDaemon = true; name = "brain-pulse-local" }.start()
            }
            return "brain pulse: lr=${p.lr} fb=${p.fb} ud=${p.ud} yaw=${p.yaw} for ${p.ms}ms"
        }
        return "brain had no action — words only"
    }

    /**
     * Ask the brain. Callback fires on a background thread with
     * the raw reply or an error line.
     *
     * v44 THE WORK VAN: the Gemini call itself now runs inside
     * the :brain doll (the bridge-ask pass — GeminiGeneration
     * .generateBridgeAsk carries this class's exact payload
     * shape, system line included), so the ladder's runs ride
     * the escort gateway like every other Gemini call.
     *
     * v46 THE DRAWER LAW: the [apiKey] parameter is USED again —
     * it rides the request to the doll (ElmRequest.geminiKey).
     * Through v45 the doll read its own copy of the encrypted
     * store, which is why a freshly saved key was invisible to
     * it until a force-stop; from v46 the caller — in the main
     * process, the drawer's one owner — hands the key over per
     * call and the doll discards it after the pass.
     * [parseReply] and [execute] are unchanged: disposal still
     * happens here, through the bridge gates.
     */
    fun ask(apiKey: String, userText: String, callback: (String?, String?) -> Unit) {
        Thread {
            try {
                val request = com.aztlan.antigravity.data.dolls.DollPayloads.ElmRequest()
                request.phase = com.aztlan.antigravity.data.brain.BrainGeneration.PHASE_BRIDGE_ASK
                request.command = userText
                request.geminiKey = apiKey
                val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitBrainGeneration(request)
                val raw = reply?.let {
                    com.aztlan.antigravity.data.brain.BrainGeneration.fromPayload(it)
                }
                when {
                    raw == null ->
                        callback(null, "the brain doll is down — its keeper is resurrecting it")
                    raw.guardDisabled ->
                        callback(null, "her brains are off after a brain death — say 'reset brain' to re-enable them")
                    !raw.talkerText.isNullOrBlank() ->
                        callback(raw.talkerText.trim(), null)
                    else ->
                        callback(null, raw.unavailableReason ?: "Gemini did not answer")
                }
            } catch (e: Exception) {
                callback(null, "couldn't reach the brain: ${e.message?.take(70)}")
            }
        }.apply { isDaemon = true; name = "ladder-gemini" }.start()
    }
}
