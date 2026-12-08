package com.pix2d.engine.utils

/**
 * Headless replacement for the Android Log-backed logger (tools/headless only).
 * Keeps the same surface so engine sources compile unchanged off-device.
 */
object Logger {
    enum class Level { VERBOSE, DEBUG, INFO, WARN, ERROR }
    var minLevel: Level = Level.INFO
    var onLog: ((String) -> Unit)? = null
    private val buffer = mutableListOf<String>()

    fun v(message: String) = echo("V", message)
    fun d(message: String) = echo("D", message)
    fun i(message: String) = echo("I", message)
    fun w(message: String) = echo("W", message)
    fun e(message: String, throwable: Throwable? = null) {
        echo("E", message + (throwable?.let { " :: ${it.message}" } ?: ""))
        if (throwable != null) throwable.printStackTrace()
    }

    private fun echo(tag: String, message: String) {
        val line = "$tag/$message"
        buffer.add(line)
        onLog?.invoke(line)
        println(line)
    }

    fun drain(): List<String> = buffer.toList()
    fun clear() = buffer.clear()
}
