package com.pix2d.engine.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.opengl.GLES30
import android.util.Log
import com.pix2d.engine.math.Color
import com.pix2d.engine.renderer.Texture
import com.pix2d.engine.scene.Scene
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Central asset database. Assets live in the project folder on disk
 * (scenes/, sprites/, audio/, prefabs/) and are addressed by relative path,
 * exactly like Unity's Assets folder.
 */
class AssetManager(private val context: Context) {
    val textures = LinkedHashMap<String, Texture>()
    val textureSources = HashMap<String, String>()
    val scenes = LinkedHashMap<String, Scene>()
    private val audio = LinkedHashMap<String, com.pix2d.engine.audio.AudioClip>()
    var projectRoot: File? = null
        private set
    var lastError: String? = null
        private set

    fun setProjectRoot(root: File) {
        projectRoot = root
        root.mkdirs()
        File(root, "Scenes").mkdirs()
        File(root, "Sprites").mkdirs()
        File(root, "Audio").mkdirs()
        File(root, "Prefabs").mkdirs()
        File(root, "Animations").mkdirs()
        File(root, "Tilemaps").mkdirs()
    }

    fun resolve(relativePath: String): File? {
        val root = projectRoot ?: return null
        return File(root, relativePath)
    }

    // -------------------------------------------------------------- textures

    fun loadTexture(relativePath: String, filterNearest: Boolean = true): Texture? {
        textures[relativePath]?.let { return it }
        val root = projectRoot
        if (root == null) { lastError = "No project loaded"; return null }
        val file = File(root, relativePath)
        if (!file.exists()) { lastError = "Missing texture: $relativePath"; return null }
        return try {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath)
            if (bitmap == null) { lastError = "Cannot decode: $relativePath"; return null }
            val texture = textureFromBitmap(bitmap, filterNearest)
            texture.name = relativePath
            bitmap.recycle()
            textures[relativePath] = texture
            textureSources[relativePath] = relativePath
            texture
        } catch (e: Exception) {
            lastError = "Texture load failed: ${e.message}"
            Log.e(TAG, "loadTexture($relativePath)", e)
            null
        }
    }

    fun textureFromBitmap(bitmap: Bitmap, filterNearest: Boolean = true): Texture {
        val texture = Texture(bitmap.width, bitmap.height)
        texture.filterMode = if (filterNearest) Texture.FilterMode.NEAREST else Texture.FilterMode.LINEAR
        texture.generate(false)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        uploadArgb(texture, pixels, bitmap.width, bitmap.height)
        return texture
    }

    private fun uploadArgb(texture: Texture, pixels: IntArray, width: Int, height: Int) {
        val buffer = ByteBuffer.allocateDirect(pixels.size * 4).order(ByteOrder.nativeOrder())
        for (pixel in pixels) {
            buffer.put((pixel shr 16 and 0xFF).toByte())
            buffer.put((pixel shr 8 and 0xFF).toByte())
            buffer.put((pixel and 0xFF).toByte())
            buffer.put((pixel ushr 24 and 0xFF).toByte())
        }
        buffer.position(0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture.textureId)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer)
        texture.applyParameters()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    /** Generates a placeholder sprite (colored rounded box with an icon glyph). */
    fun generatePlaceholder(size: Int = 64, color: Color = Color(0.4f, 0.65f, 1f, 1f)): Texture {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = color.toInt()
        val radius = size * 0.15f
        canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), radius, radius, paint)
        paint.color = 0x33FFFFFF
        canvas.drawCircle(size / 2f, size / 2f, size * 0.22f, paint)
        val texture = textureFromBitmap(bitmap)
        bitmap.recycle()
        return texture
    }

    fun ensureDefaultTextures() {
        if (textures.containsKey(DEFAULT_SPRITE)) return
        val bitmap = createDefaultSpriteBitmap()
        val texture = textureFromBitmap(bitmap)
        bitmap.recycle()
        texture.name = DEFAULT_SPRITE
        textures[DEFAULT_SPRITE] = texture
    }

    private fun createDefaultSpriteBitmap(): Bitmap {
        val size = 64
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRoundRect(2f, 2f, size - 2f, size - 2f, 8f, 8f, paint)
        paint.color = 0xFF3D7EFF.toInt()
        canvas.drawRoundRect(6f, 6f, size - 6f, size - 6f, 6f, 6f, paint)
        paint.color = 0x66FFFFFF
        canvas.drawRect(6f, 6f, size - 6f, size * 0.35f, paint)
        return bitmap
    }

    fun getTexture(path: String): Texture? = textures[path]

    fun getOrCreateTexture(path: String): Texture {
        if (path.isBlank()) return textures[DEFAULT_SPRITE] ?: generatePlaceholder()
        return textures[path] ?: loadTexture(path) ?: textures[DEFAULT_SPRITE] ?: generatePlaceholder()
    }

    fun registerTexture(path: String, texture: Texture) { textures[path] = texture }

    fun unloadTexture(path: String) {
        textures.remove(path)?.delete()
    }

    fun unloadAllTextures() {
        for (texture in textures.values) {
            if (texture !== textures[DEFAULT_SPRITE]) texture.delete()
        }
        textures.clear()
    }

    /** Scans the project Sprites folder and returns relative paths. */
    fun listSpriteFiles(): List<String> {
        val root = projectRoot ?: return emptyList()
        val dir = File(root, "Sprites")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension.lowercase() in IMAGE_EXTENSIONS }
            ?.map { "Sprites/${it.name}" }?.sorted() ?: emptyList()
    }

    fun listAudioFiles(): List<String> {
        val root = projectRoot ?: return emptyList()
        val dir = File(root, "Audio")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension.lowercase() in AUDIO_EXTENSIONS }
            ?.map { "Audio/${it.name}" }?.sorted() ?: emptyList()
    }

    fun listSceneFiles(): List<String> {
        val root = projectRoot ?: return emptyList()
        val dir = File(root, "Scenes")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension.lowercase() == "scene" }
            ?.map { "Scenes/${it.name}" }?.sorted() ?: emptyList()
    }

    /** Imports a bitmap into the project sprites folder. */
    fun importSprite(bitmap: Bitmap, desiredName: String): String? {
        val root = projectRoot ?: return null
        val dir = File(root, "Sprites")
        dir.mkdirs()
        var name = desiredName
        if (!name.contains('.')) name = "$name.png"
        var file = File(dir, name)
        var counter = 1
        while (file.exists()) {
            file = File(dir, "${name.substringBeforeLast('.')}_$counter.${name.substringAfterLast('.')}")
            counter++
        }
        return try {
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            "Sprites/${file.name}"
        } catch (e: Exception) {
            lastError = "Import failed: ${e.message}"
            null
        }
    }

    // ---------------------------------------------------------------- audio

    fun loadAudio(relativePath: String): com.pix2d.engine.audio.AudioClip? {
        audio[relativePath]?.let { return it }
        val root = projectRoot ?: return null
        val file = File(root, relativePath)
        if (!file.exists()) return null
        val clip = try {
            com.pix2d.engine.audio.AudioClip.fromWav(file.nameWithoutExtension, file.readBytes())
        } catch (e: Exception) { null }
        if (clip != null) audio[relativePath] = clip
        return clip
    }

    fun registerAudio(relativePath: String, clip: com.pix2d.engine.audio.AudioClip) { audio[relativePath] = clip }

    /** Loads every sprite in Sprites/ so scenes render immediately after open. */
    fun preloadProjectTextures() {
        for (path in listSpriteFiles()) {
            if (!textures.containsKey(path)) loadTexture(path)
        }
    }

    fun preloadProjectAudio() {
        val engine = com.pix2d.engine.core.Engine.engine ?: return
        for (path in listAudioFiles()) {
            val clip = loadAudio(path)
            if (clip != null) engine.audio.loadClip(clip)
        }
    }
    fun getAudio(relativePath: String) = audio[relativePath]

    // --------------------------------------------------------------- scenes

    fun loadScene(relativePath: String): Scene? {
        scenes[relativePath]?.let { return it }
        val root = projectRoot ?: return null
        val file = File(root, relativePath)
        if (!file.exists()) { lastError = "Missing scene: $relativePath"; return null }
        return try {
            val scene = Scene.fromJson(JSONObject(file.readText()))
            scene.filePath = relativePath
            scenes[relativePath] = scene
            scene
        } catch (e: Exception) {
            lastError = "Scene load failed: ${e.message}"
            Log.e(TAG, "loadScene($relativePath)", e)
            null
        }
    }

    fun saveScene(relativePath: String, scene: Scene): Boolean {
        val root = projectRoot ?: return false
        val file = File(root, relativePath)
        return try {
            file.parentFile?.mkdirs()
            file.writeText(scene.toJson().toString(2))
            scene.filePath = relativePath
            scenes[relativePath] = scene
            scene.isDirty = false
            true
        } catch (e: Exception) {
            lastError = "Scene save failed: ${e.message}"
            false
        }
    }

    fun forgetScene(relativePath: String) { scenes.remove(relativePath) }

    fun dispose() {
        unloadAllTextures()
        scenes.clear()
        audio.clear()
    }

    companion object {
        private const val TAG = "Pix2D/Assets"
        const val DEFAULT_SPRITE = "__default_sprite"
        val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "bmp")
        val AUDIO_EXTENSIONS = setOf("wav", "ogg", "mp3")
    }
}

/** Project level settings, saved as ProjectSettings.json. */
class ProjectSettings {
    var projectName: String = "Pix2D Project"
    var companyName: String = "Pix2D"
    var version: String = "1.0.0"
    var packageId: String = "com.pix2d.game"
    var startScene: String = "Scenes/Main.scene"
    var orientation: Orientation = Orientation.LANDSCAPE
    var targetFps: Int = 60
    var vsync: Boolean = true
    var showFps: Boolean = true
    var defaultCameraSize: Float = 6f
    var gravity: Float = -9.81f
    var pixelPerfect: Boolean = true
    var useLighting: Boolean = false
    var clearColor: Color = Color(0.08f, 0.09f, 0.13f, 1f)

    enum class Orientation { PORTRAIT, LANDSCAPE, AUTO }

    fun toJson(): JSONObject {
        val json = JSONObject()
        json.put("projectName", projectName)
        json.put("companyName", companyName)
        json.put("version", version)
        json.put("packageId", packageId)
        json.put("startScene", startScene)
        json.put("orientation", orientation.name)
        json.put("targetFps", targetFps)
        json.put("vsync", vsync)
        json.put("showFps", showFps)
        json.put("defaultCameraSize", defaultCameraSize.toDouble())
        json.put("gravity", gravity.toDouble())
        json.put("pixelPerfect", pixelPerfect)
        json.put("useLighting", useLighting)
        json.put("clearColor", JSONObject()
            .put("r", clearColor.r.toDouble()).put("g", clearColor.g.toDouble())
            .put("b", clearColor.b.toDouble()).put("a", clearColor.a.toDouble()))
        return json
    }

    fun loadFrom(json: JSONObject) {
        projectName = json.optString("projectName", projectName)
        companyName = json.optString("companyName", companyName)
        version = json.optString("version", version)
        packageId = json.optString("packageId", packageId)
        startScene = json.optString("startScene", startScene)
        runCatching { orientation = Orientation.valueOf(json.optString("orientation", "LANDSCAPE")) }
        targetFps = json.optInt("targetFps", targetFps)
        vsync = json.optBoolean("vsync", vsync)
        showFps = json.optBoolean("showFps", showFps)
        defaultCameraSize = json.optDouble("defaultCameraSize", defaultCameraSize.toDouble()).toFloat()
        gravity = json.optDouble("gravity", gravity.toDouble()).toFloat()
        pixelPerfect = json.optBoolean("pixelPerfect", pixelPerfect)
        useLighting = json.optBoolean("useLighting", useLighting)
        json.optJSONObject("clearColor")?.let {
            clearColor = Color(
                it.optDouble("r", 0.08).toFloat(), it.optDouble("g", 0.09).toFloat(),
                it.optDouble("b", 0.13).toFloat(), it.optDouble("a", 1.0).toFloat()
            )
        }
    }

    fun save(file: File): Boolean = try {
        file.writeText(toJson().toString(2)); true
    } catch (e: Exception) { false }

    fun load(file: File): Boolean = try {
        if (!file.exists()) false else { loadFrom(JSONObject(file.readText())); true }
    } catch (e: Exception) { false }

    companion object {
        fun loadOrCreate(root: File): ProjectSettings {
            val settings = ProjectSettings()
            val file = File(root, "ProjectSettings.json")
            if (file.exists()) settings.load(file) else settings.save(file)
            return settings
        }
    }
}
