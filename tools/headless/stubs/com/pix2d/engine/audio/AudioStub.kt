package com.pix2d.engine.audio

/** Headless audio recorder (tools/headless only) so script audio calls are assertable. */
class AudioEngine {
    val sfxPlayed = mutableListOf<Pair<String, Float>>()
    val musicPlayed = mutableListOf<Pair<String, Boolean>>()
    var stopped = false


    fun playSfx(name: String, volume: Float = 1f, pitch: Float = 1f, loop: Boolean = false): Boolean {
        sfxPlayed.add(name to volume); return true
    }
    fun playMusic(name: String, loop: Boolean = true): Boolean {
        musicPlayed.add(name to loop); return true
    }

    fun stopMusic() { stopped = true }
    fun dispose() {}
}
