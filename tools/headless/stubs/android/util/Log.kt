package android.util

/** Headless stand-in for android.util.Log (tools/headless only). */
object Log {
    val lines = mutableListOf<String>()

    fun v(tag: String, message: String): Int = record("V", tag, message)
    fun d(tag: String, message: String): Int = record("D", tag, message)
    fun i(tag: String, message: String): Int = record("I", tag, message)
    fun w(tag: String, message: String): Int = record("W", tag, message)
    fun e(tag: String, message: String, throwable: Throwable? = null): Int =
        record("E", tag, if (throwable == null) message else "$message (${throwable.message})")

    private fun record(level: String, tag: String, message: String): Int {
        if (lines.size < 5000) lines.add("$level/$tag: $message")
        return 0
    }
}
