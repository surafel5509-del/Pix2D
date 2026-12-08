package com.pix2d.engine.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import android.util.Log
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Logger {
    private const val TAG = "Pix2D"
    var minLevel: Level = Level.DEBUG
    var onLog: ((String) -> Unit)? = null
    enum class Level { VERBOSE, DEBUG, INFO, WARN, ERROR, NONE }

    fun v(message: String) { if (minLevel.ordinal <= Level.VERBOSE.ordinal) { Log.v(TAG, message); onLog?.invoke("V/$message") } }
    fun d(message: String) { if (minLevel.ordinal <= Level.DEBUG.ordinal) { Log.d(TAG, message); onLog?.invoke("D/$message") } }
    fun i(message: String) { if (minLevel.ordinal <= Level.INFO.ordinal) { Log.i(TAG, message); onLog?.invoke("I/$message") } }
    fun w(message: String) { if (minLevel.ordinal <= Level.WARN.ordinal) { Log.w(TAG, message); onLog?.invoke("W/$message") } }
    fun e(message: String, throwable: Throwable? = null) {
        if (minLevel.ordinal <= Level.ERROR.ordinal) {
            Log.e(TAG, message, throwable)
            onLog?.invoke("E/$message${throwable?.let { " (${it.message})" } ?: ""}")
        }
    }
}

object PerformanceMonitor {
    var frameTimeMs: Float = 0f
    var averageFrameTimeMs: Float = 0f
    var maxFrameTimeMs: Float = 0f
    var drawCalls: Int = 0
    var spriteCount: Int = 0
    var entityCount: Int = 0
    var textureCount: Int = 0
    private var frameStart: Long = 0L
    private var frameCount: Int = 0
    private var totalTime: Float = 0f

    fun beginFrame() { frameStart = System.nanoTime() }
    fun endFrame() {
        if (frameStart == 0L) return
        frameTimeMs = (System.nanoTime() - frameStart) / 1_000_000f
        totalTime += frameTimeMs
        frameCount++
        averageFrameTimeMs = totalTime / frameCount
        if (frameTimeMs > maxFrameTimeMs) maxFrameTimeMs = frameTimeMs
    }
    fun reset() { frameCount = 0; totalTime = 0f; maxFrameTimeMs = 0f; drawCalls = 0; spriteCount = 0 }
    fun summary(): String =
        "Frame %.2fms (avg %.2fms)  draw calls %d  sprites %d".format(frameTimeMs, averageFrameTimeMs, drawCalls, spriteCount)
}

object FileUtils {
    fun ensureDirectory(dir: File): Boolean = dir.exists() || dir.mkdirs()
    fun ensureDirectory(path: String): Boolean = ensureDirectory(File(path))
    fun listFiles(dir: File, extension: String? = null): List<File> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val files = dir.listFiles() ?: return emptyList()
        return files.filter { it.isFile && (extension == null || it.extension.equals(extension, true)) }
            .sortedBy { it.name.lowercase() }
    }
    fun readText(file: File): String? = try { if (file.exists()) file.readText() else null } catch (e: Exception) { null }
    fun writeText(file: File, text: String): Boolean = try {
        file.parentFile?.let { ensureDirectory(it) }
        file.writeText(text); true
    } catch (e: Exception) { Logger.e("writeText ${file.name} failed", e); false }
    fun readJson(file: File): JSONObject? = readText(file)?.let {
        try { JSONObject(it) } catch (e: Exception) { null }
    }
    fun writeJson(file: File, json: JSONObject): Boolean = writeText(file, json.toString(2))
    fun copy(source: File, destination: File): Boolean = try {
        destination.parentFile?.let { ensureDirectory(it) }
        source.copyTo(destination, overwrite = true); true
    } catch (e: Exception) { false }
    fun deleteRecursive(file: File): Boolean {
        if (file.isDirectory) file.listFiles()?.forEach { deleteRecursive(it) }
        return file.delete()
    }
    /** Creates a directory that does not exist yet, appending a numeric suffix if needed. */
    fun uniqueDirectory(parent: File, baseName: String): File {
        ensureDirectory(parent)
        var candidate = File(parent, baseName)
        var index = 1
        while (candidate.exists()) {
            candidate = File(parent, "${baseName}_$index")
            index++
        }
        ensureDirectory(candidate)
        return candidate
    }
    fun uniqueFile(dir: File, baseName: String, extension: String): File {
        var candidate = File(dir, "$baseName.$extension")
        var index = 1
        while (candidate.exists()) {
            candidate = File(dir, "${baseName}_$index.$extension")
            index++
        }
        return candidate
    }
    fun sizeOf(dir: File): Long {
        if (!dir.exists()) return 0L
        return if (dir.isFile) dir.length() else (dir.listFiles()?.sumOf { sizeOf(it) } ?: 0L)
    }
    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    }
    fun timestamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    fun externalProjectsDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "Projects").also { ensureDirectory(it) }
    }
    fun isExternalStorageWritable(): Boolean = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED
}

object JsonUtils {
    fun vec2ToJson(v: Vec2): JSONArray = JSONArray().put(v.x.toDouble()).put(v.y.toDouble())
    fun vec2FromJson(array: JSONArray?, fallback: Vec2 = Vec2.ZERO): Vec2 =
        if (array == null || array.length() < 2) fallback else Vec2(array.getDouble(0).toFloat(), array.getDouble(1).toFloat())
    fun colorToJson(c: Color): JSONObject = JSONObject()
        .put("r", c.r.toDouble()).put("g", c.g.toDouble()).put("b", c.b.toDouble()).put("a", c.a.toDouble())
    fun colorFromJson(json: JSONObject?): Color = if (json == null) Color.WHITE else Color(
        json.optDouble("r", 1.0).toFloat(), json.optDouble("g", 1.0).toFloat(),
        json.optDouble("b", 1.0).toFloat(), json.optDouble("a", 1.0).toFloat()
    )
    fun rectToJson(r: Rect): JSONObject = JSONObject()
        .put("x", r.x.toDouble()).put("y", r.y.toDouble())
        .put("width", r.width.toDouble()).put("height", r.height.toDouble())
    fun rectFromJson(json: JSONObject?): Rect = if (json == null) Rect() else Rect(
        json.optDouble("x", 0.0).toFloat(), json.optDouble("y", 0.0).toFloat(),
        json.optDouble("width", 0.0).toFloat(), json.optDouble("height", 0.0).toFloat()
    )
    fun stringArrayToList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val list = ArrayList<String>(array.length())
        for (i in 0 until array.length()) list.add(array.optString(i))
        return list
    }
}

object BitmapUtils {
    fun loadScaled(file: File, maxSize: Int = 1024): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxSize || bounds.outHeight / sample > maxSize) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: Exception) { null }
    }
    fun fitCenter(source: Bitmap, width: Int, height: Int): Bitmap {
        val scale = minOf(width.toFloat() / source.width, height.toFloat() / source.height)
        val newWidth = (source.width * scale).toInt().coerceAtLeast(1)
        val newHeight = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
    }
    fun tint(source: Bitmap, color: Color): Bitmap {
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = android.graphics.Canvas(output)
        val paint = android.graphics.Paint()
        paint.colorFilter = android.graphics.PorterDuffColorFilter(color.toInt(), android.graphics.PorterDuff.Mode.MULTIPLY)
        canvas.drawBitmap(output, 0f, 0f, paint)
        return output
    }
}

/** Fixed size object pool to avoid GC spikes in the game loop. */
class ObjectPool<T>(private val size: Int, private val factory: () -> T) {
    private val available = ArrayDeque<T>()
    init { repeat(size) { available.addLast(factory()) } }
    fun obtain(): T = available.removeLastOrNull() ?: factory()
    fun release(item: T) { if (available.size < size) available.addLast(item) }
    fun availableCount(): Int = available.size
}

/** Frame independent exponential smoothing helper. */
object Smoothing {
    fun damp(current: Float, target: Float, smoothing: Float, dt: Float): Float {
        val t = 1f - kotlin.math.exp(-smoothing * dt)
        return current + (target - current) * t
    }
    fun damp(current: Vec2, target: Vec2, smoothing: Float, dt: Float): Vec2 {
        val t = 1f - kotlin.math.exp(-smoothing * dt)
        return current + (target - current) * t
    }
    fun spring(current: Float, target: Float, velocity: Float, stiffness: Float, damping: Float, dt: Float): Pair<Float, Float> {
        val force = (target - current) * stiffness - velocity * damping
        val newVelocity = velocity + force * dt
        val newPosition = current + newVelocity * dt
        return Pair(newPosition, newVelocity)
    }
}
