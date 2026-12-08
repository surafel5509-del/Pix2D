package com.pix2d.engine.project

import com.pix2d.engine.math.Color
import org.json.JSONObject
import java.io.File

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
