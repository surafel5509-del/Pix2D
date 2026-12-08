package com.pix2d.editor.project

import android.content.Context
import com.pix2d.engine.assets.ProjectSettings
import com.pix2d.engine.utils.FileUtils
import com.pix2d.engine.utils.Logger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Metadata for one file inside the project (scene, sprite, audio, prefab). */
data class ProjectAsset(
    val name: String,
    val relativePath: String,
    val type: AssetType,
    val sizeBytes: Long = 0L,
    val modified: Long = 0L
) {
    enum class AssetType { SCENE, SPRITE, AUDIO, PREFAB, ANIMATION, TILEMAP, FOLDER, UNKNOWN }

    val displayName: String get() = name.substringBeforeLast('.', name)
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
}

/**
 * A Pix2D project on disk:
 *
 *   ProjectName/
 *     ProjectSettings.json
 *     Scenes/<name>.scene
 *     Sprites/<name>.png
 *     Audio/<name>.wav
 *     Prefabs/<name>.prefab
 *     Animations/<name>.anim
 *     Tilemaps/<name>.tilemap
 */
class Project(
    val root: File,
    var settings: ProjectSettings = ProjectSettings()
) {
    val name: String get() = settings.projectName
    val scenesDir: File get() = File(root, "Scenes")
    val spritesDir: File get() = File(root, "Sprites")
    val audioDir: File get() = File(root, "Audio")
    val prefabsDir: File get() = File(root, "Prefabs")
    val animationsDir: File get() = File(root, "Animations")
    val tilemapsDir: File get() = File(root, "Tilemaps")
    val settingsFile: File get() = File(root, "ProjectSettings.json")

    fun ensureStructure() {
        FileUtils.ensureDirectory(root)
        listOf(scenesDir, spritesDir, audioDir, prefabsDir, animationsDir, tilemapsDir).forEach {
            FileUtils.ensureDirectory(it)
        }
    }

    fun saveSettings(): Boolean = settings.save(settingsFile)

    fun loadSettings(): Boolean {
        val loaded = settings.load(settingsFile)
        return loaded
    }

    /** Set when the last create/template/save operation degraded, for the UI to show. */
    var lastError: String? = null
        private set

    fun clearLastError() { lastError = null }

    fun delete(): Boolean = FileUtils.deleteRecursive(root)

    fun totalSize(): Long = FileUtils.sizeOf(root)

    fun spriteFiles(): List<ProjectAsset> = FileUtils.listFiles(spritesDir).map {
        ProjectAsset(it.name, "Sprites/${it.name}", ProjectAsset.AssetType.SPRITE, it.length(), it.lastModified())
    }

    fun audioFiles(): List<ProjectAsset> = FileUtils.listFiles(audioDir).map {
        ProjectAsset(it.name, "Audio/${it.name}", ProjectAsset.AssetType.AUDIO, it.length(), it.lastModified())
    }

    fun sceneFiles(): List<ProjectAsset> = FileUtils.listFiles(scenesDir, "scene").map {
        ProjectAsset(it.name, "Scenes/${it.name}", ProjectAsset.AssetType.SCENE, it.length(), it.lastModified())
    }

    fun prefabFiles(): List<ProjectAsset> = FileUtils.listFiles(prefabsDir, "prefab").map {
        ProjectAsset(it.name, "Prefabs/${it.name}", ProjectAsset.AssetType.PREFAB, it.length(), it.lastModified())
    }

    fun animationFiles(): List<ProjectAsset> = FileUtils.listFiles(animationsDir, "anim").map {
        ProjectAsset(it.name, "Animations/${it.name}", ProjectAsset.AssetType.ANIMATION, it.length(), it.lastModified())
    }

    fun allAssets(): List<ProjectAsset> =
        sceneFiles() + spriteFiles() + audioFiles() + prefabFiles() + animationFiles()

    fun createSceneFile(sceneName: String): String {
        ensureStructure()
        val safeName = sanitize(sceneName)
        val file = FileUtils.uniqueFile(scenesDir, safeName, "scene")
        FileUtils.writeText(file, JSONObject().put("format", 2).put("name", safeName).put("entities", JSONArray()).toString(2))
        return "Scenes/${file.name}"
    }

    fun renameScene(oldRelative: String, newName: String): String? {
        val oldFile = File(root, oldRelative)
        if (!oldFile.exists()) return null
        val safeName = sanitize(newName)
        val newFile = FileUtils.uniqueFile(scenesDir, safeName, "scene")
        if (!oldFile.renameTo(newFile)) return null
        if (settings.startScene == oldRelative) {
            settings.startScene = "Scenes/${newFile.name}"
            saveSettings()
        }
        return "Scenes/${newFile.name}"
    }

    fun deleteAsset(relativePath: String): Boolean {
        val file = File(root, relativePath)
        if (file.exists()) return file.delete()
        return false
    }

    /** Copies every project file into a zip-able staging folder. */
    // ------------------------------------------------------------- prefabs

    /** Serializes one entity (with its whole child tree) into a .prefab file. */
    fun savePrefab(prefabName: String, entity: com.pix2d.engine.ecs.Entity): String? {
        return try {
            ensureStructure()
            val file = FileUtils.uniqueFile(prefabsDir, sanitize(prefabName).ifBlank { "Prefab" }, "prefab")
            val json = com.pix2d.engine.scene.Scene.prefabToJson(entity)
            FileUtils.writeJson(file, json)
            "Prefabs/${file.name}"
        } catch (e: Exception) {
            Logger.e("Failed to save prefab", e)
            null
        }
    }

    /** Instantiates a prefab file into [scene] and returns the new root entity. */
    fun instantiatePrefab(relativePath: String, scene: com.pix2d.engine.scene.Scene, at: com.pix2d.engine.math.Vec2? = null): com.pix2d.engine.ecs.Entity? {
        return try {
            val file = File(root, relativePath)
            if (!file.exists()) return null
            val json = JSONObject(file.readText())
            val entity = com.pix2d.engine.scene.Scene.entityFromJson(json, scene)
            if (entity != null && at != null) entity.transform.position = at
            if (entity != null) {
                entity.addComponent(com.pix2d.engine.components.PrefabInstance().apply { prefabPath = relativePath })
                scene.isDirty = true
            }
            entity
        } catch (e: Exception) {
            Logger.e("Failed to instantiate prefab $relativePath", e)
            null
        }
    }

    fun deletePrefab(relativePath: String): Boolean = deleteAsset(relativePath)

    // ---------------------------------------------------------- animations

    /** Saves a sprite-sheet clip description so it can be re-used by animators. */
    fun saveAnimationClip(clipName: String, spritePath: String, columns: Int, rows: Int,
                          framerate: Float, startIndex: Int, frameCount: Int, loop: Boolean): String? {
        return try {
            ensureStructure()
            val file = FileUtils.uniqueFile(animationsDir, sanitize(clipName).ifBlank { "Clip" }, "anim")
            val json = JSONObject()
            json.put("format", 1)
            json.put("name", file.nameWithoutExtension)
            json.put("sprite", spritePath)
            json.put("columns", columns)
            json.put("rows", rows)
            json.put("framerate", framerate.toDouble())
            json.put("startIndex", startIndex)
            json.put("frameCount", frameCount)
            json.put("loop", loop)
            FileUtils.writeJson(file, json)
            "Animations/${file.name}"
        } catch (e: Exception) {
            Logger.e("Failed to save animation", e)
            null
        }
    }

    fun animationFilesList(): List<ProjectAsset> = FileUtils.listFiles(animationsDir, "anim").map {
        ProjectAsset(it.name, "Animations/${it.name}", ProjectAsset.AssetType.ANIMATION, it.length(), it.lastModified())
    }

    /** Loads a saved clip into a runtime [com.pix2d.engine.animation.AnimationClip]. */
    fun loadAnimationClip(relativePath: String, texture: com.pix2d.engine.renderer.Texture?): com.pix2d.engine.animation.AnimationClip? {
        return try {
            val file = File(root, relativePath)
            if (!file.exists()) return null
            val json = JSONObject(file.readText())
            val tex = texture ?: engineTextureFor(json.optString("sprite", "")) ?: return null
            com.pix2d.engine.animation.AnimationClip.fromSpriteSheet(
                json.optString("name", file.nameWithoutExtension),
                tex,
                json.optInt("columns", 4),
                json.optInt("rows", 1),
                json.optDouble("framerate", 12.0).toFloat(),
                json.optInt("startIndex", 0),
                json.optInt("frameCount", -1).let { if (it <= 0) json.optInt("columns", 4) * json.optInt("rows", 1) else it },
                json.optBoolean("loop", true)
            )
        } catch (e: Exception) {
            Logger.e("Failed to load animation $relativePath", e)
            null
        }
    }

    /** Texture lookup hook installed by the editor once the GL context exists. */
    var textureProvider: ((String) -> com.pix2d.engine.renderer.Texture?)? = null

    private fun engineTextureFor(spritePath: String): com.pix2d.engine.renderer.Texture? {
        if (spritePath.isBlank()) return null
        return textureProvider?.invoke(spritePath)
    }

    fun exportCopy(context: Context): File {
        val target = File(context.getExternalFilesDir(null) ?: context.filesDir, "Exports/$name-${FileUtils.timestamp()}").also {
            FileUtils.ensureDirectory(it)
        }
        copyRecursive(root, target)
        return target
    }

    /**
     * Builds a distributable game package: the whole project plus a manifest
     * describing the runtime, zipped as `Name.pix2d.zip` inside Exports/.
     */
    fun exportGamePackage(context: Context): File? {
        return try {
            val exportDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "Exports").also {
                FileUtils.ensureDirectory(it)
            }
            val stamp = FileUtils.timestamp()
            val zipFile = File(exportDir, "$name-$stamp.pix2d.zip")
            val manifest = JSONObject().apply {
                put("engine", "Pix2D")
                put("engineVersion", com.pix2d.engine.core.BuildInfo.VERSION)
                put("format", 1)
                put("project", settings.projectName)
                put("packageId", settings.packageId)
                put("startScene", settings.startScene)
                put("created", stamp)
                put("scenes", JSONArray(sceneFiles().map { it.relativePath }))
                put("sprites", JSONArray(spriteFiles().map { it.relativePath }))
                put("audio", JSONArray(audioFiles().map { it.relativePath }))
                put("prefabs", JSONArray(prefabFiles().map { it.relativePath }))
                put("animations", JSONArray(animationFilesList().map { it.relativePath }))
            }
            java.util.zip.ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
                fun entry(entryName: String, bytes: ByteArray) {
                    zip.putNextEntry(java.util.zip.ZipEntry(entryName))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                entry("manifest.json", manifest.toString(2).toByteArray())
                root.walkTopDown().filter { it.isFile && it.extension != "zip" }.forEach { file ->
                    val relative = file.relativeTo(root).path.replace(File.separatorChar, '/')
                    entry(relative, file.readBytes())
                }
            }
            zipFile
        } catch (e: Exception) {
            Logger.e("Game package export failed", e)
            null
        }
    }

    private fun copyRecursive(source: File, target: File) {
        if (source.isDirectory) {
            FileUtils.ensureDirectory(target)
            source.listFiles()?.forEach { copyRecursive(it, File(target, it.name)) }
        } else {
            FileUtils.copy(source, target)
        }
    }

    companion object {
        fun sanitize(name: String): String {
            val safe = name.trim().replace(Regex("[^A-Za-z0-9 _-]"), "_").replace(Regex("\\s+"), "_")
            return safe.ifBlank { "Project" }
        }

        /** Why the last [create] returned null, for the launcher to display. */
        var lastCreationError: String? = null
            private set

        fun create(context: Context, projectName: String, template: Template = Template.EMPTY_2D, location: File? = null): Project? {
            lastCreationError = null
            return try {
                val baseDir = location ?: FileUtils.externalProjectsDir(context)
                val safe = sanitize(projectName)
                val root = FileUtils.uniqueDirectory(baseDir, safe)
                val settings = ProjectSettings().apply {
                    this.projectName = safe
                    packageId = "com.pix2d.${safe.lowercase().replace("_", "")}"
                }
                val project = Project(root, settings)
                project.ensureStructure()
                if (!project.saveSettings()) {
                    project.lastError = "Could not write ProjectSettings.json in $root"
                }
                project.applyTemplate(template, context)
                // Verify what was written: a project that opens into nothing looks
                // like a crash to the user, so treat it as one and say why.
                val check = project.validateStartScene()
                if (!check.ok) {
                    // Keep both causes: the write error explains *why* the scene is
                    // missing, so losing it makes the failure undiagnosable.
                    project.lastError = listOfNotNull(project.lastError, check.warning)
                        .joinToString(" | ")
                }
                project
            } catch (e: Throwable) {
                // Creation must never crash the launcher: return null and let the
                // caller (which lives in another module) show a message.
                Logger.e("Project creation failed", e)
                lastCreationError = "${e.javaClass.simpleName}: ${e.message ?: "no message"}"
                null
            }
        }

        /** Copies an existing project folder into a new project of the same name + _copy. */
        fun duplicate(context: Context, requestedName: String, source: File): Project? {
            return try {
                val root = FileUtils.uniqueDirectory(FileUtils.externalProjectsDir(context), sanitize(requestedName))
                if (!com.pix2d.engine.project.ProjectStore.duplicate(source, root)) {
                    FileUtils.deleteRecursive(root)
                    return null
                }
                // Keep the copied settings (name, start scene) but fix an empty name.
                val settings = ProjectSettings.loadOrCreate(root)
                if (settings.projectName.isBlank()) settings.projectName = root.name
                val project = Project(root, settings)
                project.ensureStructure()
                project.saveSettings()
                project
            } catch (e: Throwable) {
                Logger.e("Project duplication failed", e)
                null
            }
        }

        fun open(root: File): Project? {
            if (!root.exists() || !root.isDirectory) return null
            val settings = ProjectSettings.loadOrCreate(root)
            val project = Project(root, settings)
            project.ensureStructure()
            return project
        }

        /**
         * Removes folders left behind by an interrupted creation (a crash, the
         * process being killed, storage full). A folder with no ProjectSettings.json
         * and no scene would otherwise show up as a project that refuses to open.
         */
        fun cleanupBrokenProjects(context: Context): List<String> =
            com.pix2d.engine.project.ProjectStore.cleanupBroken(FileUtils.externalProjectsDir(context))

        fun listProjects(context: Context): List<File> {
            val base = FileUtils.externalProjectsDir(context)
            return base.listFiles { file -> file.isDirectory }?.sortedByDescending { it.lastModified() } ?: emptyList()
        }
    }

    /**
     * Fills the project with starter content.
     *
     * Delegates to [com.pix2d.engine.project.ProjectStore], which the headless
     * bench exercises against a real temp directory: it is best-effort (a missing
     * bundled asset or a template that fails to build degrades to a minimal scene
     * instead of leaving the project unopenable) and always reports why through
     * [lastError].
     */
    fun applyTemplate(template: Template, context: Context? = null) {
        val kind = when (template) {
            Template.EMPTY_2D -> com.pix2d.engine.assets.Templates.Kind.EMPTY_2D
            Template.PLATFORMER -> com.pix2d.engine.assets.Templates.Kind.PLATFORMER
            Template.TOP_DOWN -> com.pix2d.engine.assets.Templates.Kind.TOP_DOWN
        }
        val installAssets: ((String) -> Boolean)? = context?.let { ctx ->
            { assetPath: String ->
                val item = com.pix2d.engine.assets.AssetLibrary.items
                    .firstOrNull { it.relativePath == assetPath }
                item != null && com.pix2d.engine.assets.AssetLibrary.install(ctx, root, item) != null
            }
        }
        // ProjectStore writes ProjectSettings.json (named after the folder) and is
        // the single owner of the project-folder layout, so the settings object this
        // Maker instance holds is replaced by what actually landed on disk.
        val result = com.pix2d.engine.project.ProjectStore.create(
            root, root.name, kind, installAssets
        )
        // Re-read rather than mutate: the settings on disk are the source of truth
        // (the folder name is the project name, and ProjectStore owned the layout).
        val stored = com.pix2d.engine.project.ProjectSettings()
        if (stored.load(settingsFile)) settings = stored
        val writtenScene = result.scenePath
        if (writtenScene != null) settings.startScene = writtenScene
        settings.orientation = com.pix2d.engine.project.ProjectSettings.Orientation.LANDSCAPE
        saveSettings()
        lastError = result.warning
    }

    /** Reads the scene back and reports whether the project is actually openable. */
    fun validateStartScene(): com.pix2d.engine.project.ProjectStore.Result =
        com.pix2d.engine.project.ProjectStore.validate(root, settings.startScene)

    /** Saves through the verified writer, so "saved" always means "on disk". */
    fun saveScene(relativePath: String, scene: com.pix2d.engine.scene.Scene): Boolean {
        val error = com.pix2d.engine.project.ProjectStore.writeScene(root, relativePath, scene)
        if (error != null) {
            lastError = "Save failed for $relativePath: $error"
            Logger.e(lastError!!)
            return false
        }
        lastError = null
        scene.isDirty = false
        return true
    }

    fun loadScene(relativePath: String): com.pix2d.engine.scene.Scene? {
        val file = File(root, relativePath)
        if (!file.exists()) return null
        return try {
            val scene = com.pix2d.engine.scene.Scene.fromJson(JSONObject(file.readText()))
            scene.filePath = relativePath
            scene
        } catch (e: Exception) {
            Logger.e("Failed to load scene $relativePath", e)
            null
        }
    }

    enum class Template(val label: String, val description: String) {
        EMPTY_2D("Empty 2D", "Camera and scene, ready for your own art"),
        PLATFORMER("Platformer", "Player, ground and platforms with physics"),
        TOP_DOWN("Top Down", "8-way movement player over a tile floor")
    }
}
