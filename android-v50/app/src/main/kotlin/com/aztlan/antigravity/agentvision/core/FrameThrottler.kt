package com.aztlan.antigravity.agentvision.core

/** Lets at most one frame through per [minIntervalMs]. */
class FrameThrottler(
    private val minIntervalMs: Long,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private var last: Long? = null

    @Synchronized
    fun shouldPass(): Boolean {
        val now = clock()
        val l = last
        return if (l == null || now - l >= minIntervalMs) {
            last = now
            true
        } else false
    }
}
