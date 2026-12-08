package com.pix2d.engine.utils

/**
 * Failure boundary for the game loop.
 *
 * The engine runs user-authored content: scripts the user attached, scenes the
 * user built, art the user imported. Any of it can throw. On Android an uncaught
 * exception on the GL render thread ends the process — "Pix2D keeps stopping" —
 * which also loses the user's unsaved scene. So every frame step runs through
 * this boundary: a throw is logged, counted and reported, the frame is abandoned,
 * and the next frame is attempted normally.
 *
 * Repeats are rate limited: a scene stuck in a failure loop would otherwise write
 * a log line per frame (60/s) and flood the UI. The first few failures keep full
 * stack traces; then only a single "still failing" notice is emitted.
 */
class FrameBoundary(
    private val logger: (String, Throwable?) -> Unit = { message, error -> Logger.e(message, error) }
) {

    /** Failures seen back to back without a successful frame in between. */
    var consecutiveFailures: Int = 0
        private set

    /** Failures since the last [reset]. */
    var totalFailures: Int = 0
        private set

    /** Frames that completed without throwing since the last [reset]. */
    var successes: Long = 0L
        private set

    /** Message of the most recent failure, or null if nothing has failed. */
    var lastFailure: String? = null
        private set

    /** Called once per failure with the message (rate limited by the caller if it cares). */
    var onFailure: ((String) -> Unit)? = null

    /** Set when the same failure has repeated so often that logging backed off. */
    var isBackingOff: Boolean = false
        private set

    fun reset() {
        consecutiveFailures = 0
        totalFailures = 0
        successes = 0
        lastFailure = null
        isBackingOff = false
    }

    /**
     * Runs [step] inside the boundary. Returns true when it completed, false when
     * it threw (the failure has then been recorded and logged).
     */
    inline fun guard(step: String, crossinline block: () -> Unit): Boolean =
        run(step) { block() }

    /** Non-inline variant, for callers that need to keep their own stack frames small. */
    fun run(step: String, block: () -> Unit): Boolean {
        return try {
            block()
            successes++
            consecutiveFailures = 0
            isBackingOff = false
            true
        } catch (t: Throwable) {
            onCaught(step, t)
            false
        }
    }

    /**
     * Records [t] as a frame failure. Public so a host can route its own failures
     * (for example an error reported from a GL callback) through the same counter.
     */
    fun onCaught(step: String, t: Throwable) {
        consecutiveFailures++
        totalFailures++
        val message = "$step failed (${t.javaClass.simpleName}): ${t.message ?: "no message"}"
        lastFailure = message

        // Full detail for the first failures, then a single notice, then silence.
        when {
            consecutiveFailures <= MAX_FULL_LOGS -> logger(message, t)
            consecutiveFailures == BACKOFF_NOTICE_AT -> {
                isBackingOff = true
                logger("$message — still failing after $consecutiveFailures frames; suppressing repeats", null)
            }
        }
        if (consecutiveFailures <= MAX_FULL_LOGS) onFailure?.invoke(message)
    }

    /** True when the loop is failing repeatedly (the host should offer a way out). */
    val isBroken: Boolean get() = consecutiveFailures >= BROKEN_AFTER

    companion object {
        /** Failures logged with a full stack trace before backing off. */
        const val MAX_FULL_LOGS = 3
        /** Frame at which the "suppressing repeats" notice is written. */
        const val BACKOFF_NOTICE_AT = 8
        /** Consecutive failures that mean the current scene cannot be rendered. */
        const val BROKEN_AFTER = 30
    }
}
