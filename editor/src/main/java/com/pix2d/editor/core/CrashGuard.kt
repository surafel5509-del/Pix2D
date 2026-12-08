package com.pix2d.editor.core

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import com.pix2d.editor.ui.Theme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps Pix2D alive when a screen throws.
 *
 * A game engine runs user-authored content — scripts, scenes, imported art — so a
 * single bad frame or a bad project must never be able to kill the process and
 * lose whatever the user was working on. [CrashGuard] installs an
 * [Thread.UncaughtExceptionHandler] that:
 *
 *  * writes the full stack trace to `files/logs/pix2d.log` (survives restarts,
 *    readable without adb),
 *  * shows a short, human message with the failure instead of the OS dialog,
 *  * returns to the dashboard (or the previous screen) rather than exiting,
 *  * gives up only if the app is crashing repeatedly in a tight loop, so a
 *    genuinely unusable state cannot spin forever.
 *
 * Install once from [Application.onCreate] — see `Pix2DApp`.
 */
object CrashGuard {

    private const val TAG = "Pix2D/CrashGuard"
    private const val MAX_RECOVERIES_PER_MINUTE = 6
    private const val LOG_FILE = "pix2d.log"

    private lateinit var app: Application
    private var installed = false
    private var defaultHandler: Thread.UncaughtExceptionHandler? = null
    private val recoveryTimes = ArrayDeque<Long>()
    private var lastMessage: String? = null

    /** Last failure text, for the dashboard banner. */
    val lastCrash: String? get() = lastMessage

    private var currentActivity: Activity? = null

    fun install(application: Application) {
        if (installed) return
        installed = true
        app = application
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable -> handle(thread, throwable) }
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { currentActivity = activity }
            override fun onActivityStarted(activity: Activity) { currentActivity = activity }
            override fun onActivityResumed(activity: Activity) { currentActivity = activity }
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                if (currentActivity === activity) currentActivity = null
            }
        })
        Log.i(TAG, "Installed")
    }

    private fun handle(thread: Thread, throwable: Throwable) {
        val now = System.currentTimeMillis()
        lastMessage = "${throwable.javaClass.simpleName}: ${throwable.message ?: "no message"}"

        val isMainThread = thread === android.os.Looper.getMainLooper().thread
        val canRecover = isMainThread && recordRecovery(now)

        writeLog(thread, throwable, recovered = canRecover)

        if (!canRecover) {
            // Repeated rapid failures: hand back to the platform instead of
            // looping forever. The log is already on disk.
            Log.e(TAG, "Too many recent failures; letting the platform handle it", throwable)
            defaultHandler?.uncaughtException(thread, throwable)
            return
        }

        Log.e(TAG, "Recovered from ${lastMessage}", throwable)

        val activity = currentActivity
        if (activity == null) {
            // Nothing to show it in — the system will restart the app entry point.
            return
        }
        val message = lastMessage ?: "Unknown error"
        activity.runOnUiThread {
            runCatching {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                Theme.toast(activity, "Pix2D recovered from an error\n$message")
                // Bounce back to the launcher so the user always lands somewhere sane.
                // The launcher itself is detected by its intent, not by type: :editor
                // must not depend on :app.
                if (!isLauncher(activity)) goHome(activity)
            }
        }
    }

    private fun isLauncher(activity: Activity): Boolean = runCatching {
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.component?.className ==
            activity.javaClass.name
    }.getOrDefault(false)

    /** Sends the app back to its launcher/dashboard activity. */
    private fun goHome(activity: Activity) {
        runCatching {
            val intent = app.packageManager.getLaunchIntentForPackage(app.packageName)
            if (intent != null) {
                intent.addFlags(
                    android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                )
                app.startActivity(intent)
            }
            activity.finish()
        }
    }

    private fun recordRecovery(now: Long): Boolean {
        while (recoveryTimes.isNotEmpty() && now - recoveryTimes.first() > 60_000L) {
            recoveryTimes.removeFirst()
        }
        recoveryTimes.addLast(now)
        return recoveryTimes.size <= MAX_RECOVERIES_PER_MINUTE
    }

    private fun writeLog(thread: Thread, throwable: Throwable, recovered: Boolean) {
        runCatching {
            val dir = File(app.filesDir, "logs").apply { mkdirs() }
            val file = File(dir, LOG_FILE)
            if (file.exists() && file.length() > 512 * 1024) file.delete()
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            file.appendText(
                buildString {
                    append("$stamp  ${if (recovered) "RECOVERED" else "FATAL"} on ${thread.name}\n")
                    append("${throwable.javaClass.name}: ${throwable.message}\n")
                    var cause: Throwable? = throwable.cause
                    var depth = 0
                    while (cause != null && depth < 3) {
                        append("  caused by ${cause.javaClass.name}: ${cause.message}\n")
                        cause = cause.cause
                        depth++
                    }
                    throwable.stackTrace.take(40).forEach { append("    at $it\n") }
                    append("\n")
                }
            )
        }
    }

    /** Records a handled (non-fatal) failure so it reaches the same log. */
    fun record(context: Context, where: String, throwable: Throwable) {
        lastMessage = "${throwable.javaClass.simpleName}: ${throwable.message ?: "no message"}"
        runCatching {
            val dir = File(context.filesDir, "logs").apply { mkdirs() }
            val file = File(dir, LOG_FILE)
            if (file.exists() && file.length() > 512 * 1024) file.delete()
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            file.appendText(
                buildString {
                    append("$stamp  HANDLED ($where)\n")
                    append("${throwable.javaClass.name}: ${throwable.message}\n")
                    throwable.stackTrace.take(30).forEach { append("    at $it\n") }
                    append("\n")
                }
            )
        }
    }

    /** Path of the log file, for the dashboard's "error log" affordance. */
    fun logFile(context: Context): File = File(File(context.filesDir, "logs"), LOG_FILE)

    fun readLog(context: Context, maxChars: Int = 4000): String? = runCatching {
        val file = logFile(context)
        if (!file.exists()) null else file.readText().takeLast(maxChars)
    }.getOrNull()

    fun clearLog(context: Context) {
        runCatching { logFile(context).delete() }
    }
}
