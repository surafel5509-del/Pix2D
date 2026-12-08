package com.pix2d.engine.core

/** Headless script clock (tools/headless only); tests advance it explicitly. */
object Time {
    var deltaTime: Float = 1f / 60f
    var unscaledDeltaTime: Float = 1f / 60f
    var time: Float = 0f
    var frameCount: Long = 0
    var timeScale: Float = 1f
    var realtimeSinceStartup: Float = 0f

    fun advance(dt: Float) {
        deltaTime = dt * timeScale
        unscaledDeltaTime = dt
        time += deltaTime
        realtimeSinceStartup += dt
        frameCount++
    }
    fun reset() { deltaTime = 1f / 60f; unscaledDeltaTime = 1f / 60f; time = 0f; frameCount = 0; timeScale = 1f }
}
