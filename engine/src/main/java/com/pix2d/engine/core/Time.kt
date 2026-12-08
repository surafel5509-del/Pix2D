package com.pix2d.engine.core

/** Frame timing, matching Unity's Time API shape. */
object Time {
    /** Seconds since the previous frame, scaled by [timeScale]. */
    var deltaTime: Float = 0f
        private set
    /** Seconds since play mode started, scaled. */
    var time: Float = 0f
        private set
    /** Real seconds since play mode started, never scaled. */
    var unscaledTime: Float = 0f
        private set
    var unscaledDeltaTime: Float = 0f
        private set
    var timeScale: Float = 1f
    var fixedDeltaTime: Float = 1f / 60f
    var maximumDeltaTime: Float = 0.1f
    var frameCount: Int = 0
        private set
    var realtimeSinceStartup: Float = 0f
        private set

    private var lastFrameNanos: Long = 0L
    private var startNanos: Long = 0L
    private var settlePending: Boolean = false

    fun reset() {
        deltaTime = 0f; time = 0f; unscaledTime = 0f; unscaledDeltaTime = 0f
        frameCount = 0; startNanos = 0L; lastFrameNanos = 0L; realtimeSinceStartup = 0f
        settlePending = false
    }

    /** Call when the render loop resumes after being idle (on-demand rendering). */
    fun settle() { settlePending = true }

    fun tick(nowNanos: Long = System.nanoTime()) {
        if (startNanos == 0L) {
            startNanos = nowNanos; lastFrameNanos = nowNanos
            return
        }
        if (lastFrameNanos == 0L) lastFrameNanos = nowNanos
        if (settlePending) {
            // First frame after an idle period: swallow the gap so nothing jumps.
            settlePending = false
            lastFrameNanos = nowNanos
            deltaTime = 0f
            unscaledDeltaTime = 0f
            frameCount++
            return
        }
        var raw = (nowNanos - lastFrameNanos) / 1_000_000_000f
        lastFrameNanos = nowNanos
        if (raw < 0f) raw = 0f
        if (raw > maximumDeltaTime) raw = maximumDeltaTime
        unscaledDeltaTime = raw
        unscaledTime += raw
        deltaTime = raw * timeScale
        time += deltaTime
        realtimeSinceStartup = (nowNanos - startNanos) / 1_000_000_000f
        frameCount++
    }

    /** Legacy overload accepting milliseconds. */
    fun update(nowMillis: Long) = tick(nowMillis * 1_000_000L)

    val fps: Float get() = if (unscaledDeltaTime <= 0f) 0f else 1f / unscaledDeltaTime
    val smoothFps: Float get() = fps
    fun waitForSeconds(seconds: Float): Float = seconds
}
