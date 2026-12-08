package com.pix2d.engine.core

import com.pix2d.engine.audio.AudioEngine
import com.pix2d.engine.ecs.World
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.scene.Scene

/**
 * Static runtime accessors used by gameplay scripts, mirroring the Android
 * Engine object for the headless bench (tools/headless only). A test installs
 * the active world before running script logic.
 */
object Engine {
    var world: World? = null
    var scene: Scene? = null
    var physics: com.pix2d.engine.physics.PhysicsWorld? = null
    var audio: AudioEngine? = null
    var screenSize: Vec2 = Vec2(1080f, 1920f)

    fun scheduleTimer(seconds: Float, callback: () -> Unit) {
        TimerQueue.schedule(seconds, callback)
    }

    fun screenToWorld(screen: Vec2): Vec2 = screen
}

/** Deterministic timer queue so script timers can be advanced by tests. */
object TimerQueue {
    private data class Entry(val due: Float, val order: Int, val callback: () -> Unit)
    private val entries = mutableListOf<Entry>()
    private var order = 0

    fun schedule(seconds: Float, callback: () -> Unit) {
        entries.add(Entry(seconds, order++, callback))
    }

    fun tick(dt: Float) {
        val due = entries.filter { it.due <= dt }.sortedWith(compareBy({ it.due }, { it.order }))
        entries.removeAll(due)
        for (e in due) e.callback()
        for (i in entries.indices) entries[i] = entries[i].copy(due = entries[i].due - dt)
    }

    fun clear() { entries.clear() }
    fun count(): Int = entries.size
}
