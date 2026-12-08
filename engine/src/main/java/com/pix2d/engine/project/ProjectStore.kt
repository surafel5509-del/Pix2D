package com.pix2d.engine.project

import com.pix2d.engine.assets.Templates
import com.pix2d.engine.components.CameraComponent
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.scene.Scene
import com.pix2d.engine.utils.FileUtils
import com.pix2d.engine.utils.Logger
import org.json.JSONObject
import java.io.File

/**
 * Creates, validates and repairs project folders.
 *
 * This lives in the engine (not the Maker) for two reasons: project folders are a
 * runtime concern — the player reads them — and, more importantly, this is the
 * code path that decides whether "New Project" produces something the Maker can
 * open. Keeping it Android-free means the headless bench can build a real project
 * on a temp directory and assert the result is openable, which is exactly the
 * thing that used to fail on device.
 */
object ProjectStore {

    const val SETTINGS_FILE = "ProjectSettings.json"
    val FOLDERS = listOf("Scenes", "Sprites", "Audio", "Prefabs", "Animations", "Tilemaps")

    /**
     * Outcome of a create/repair pass.
     *
     * [ok] is true only when the project has a settings file *and* a start scene
     * that parses. [warning] carries a non-fatal degradation (a missing starter
     * asset, a template that had to be replaced by the fallback scene).
     */
    data class Result(
        val ok: Boolean,
        val scenePath: String?,
        val entityCount: Int,
        val warning: String? = null
    )

    fun ensureStructure(root: File): Boolean {
        FileUtils.ensureDirectory(root)
        var ok = true
        for (folder in FOLDERS) {
            if (!FileUtils.ensureDirectory(File(root, folder))) ok = false
        }
        return ok
    }

    /**
     * Builds [kind]'s starter scene and writes a complete project into [root].
     *
     * Never throws: every step is guarded, and a failure to build the template
     * degrades to a minimal scene so the project always opens. [installAssets] is
     * given each asset path the template needs and returns true when it landed.
     */
    fun create(
        root: File,
        name: String,
        kind: Templates.Kind,
        installAssets: ((String) -> Boolean)? = null
    ): Result {
        var warning: String? = null
        try {
            if (!ensureStructure(root)) {
                return Result(false, null, 0, "Project folder could not be created at $root")
            }

            // 1) Starter assets. Missing art degrades the look, not the project.
            if (installAssets != null) {
                val wanted = runCatching { Templates.assetsUsedBy(kind) }.getOrDefault(emptyList())
                val missing = wanted.filterNot { runCatching { installAssets(it) }.getOrDefault(false) }
                if (missing.isNotEmpty()) {
                    warning = "Starter assets missing: ${missing.joinToString(", ")}"
                    Logger.w(warning)
                }
            }

            // 2) The scene. A template that fails must not leave the project empty.
            var built: Scene? = runCatching { Templates.build(kind, Templates.NullTextures) }
                .onFailure {
                    warning = "Template ${kind.label} failed to build (${it.message}); using an empty scene"
                    Logger.e("Template build failed for $kind", it)
                }
                .getOrNull()
            if (built == null) built = fallbackScene()

            val sceneFile = "${Templates.sceneFileName(kind)}"
            val relative = "Scenes/$sceneFile"
            val writeError = writeScene(root, relative, built)
            if (writeError != null) {
                return Result(false, relative, 0, "Could not write $relative: $writeError")
            }

            // 3) Settings point at the file that was actually written.
            val settings = ProjectSettings().apply {
                projectName = name
                packageId = "com.pix2d.${name.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "game" }}"
                startScene = relative
                orientation = ProjectSettings.Orientation.LANDSCAPE
            }
            if (!settings.save(File(root, SETTINGS_FILE))) {
                return Result(false, relative, 0, "Could not write $SETTINGS_FILE")
            }

            return Result(true, relative, built.world.entityCount(), warning)
        } catch (t: Throwable) {
            Logger.e("Project creation failed at $root", t)
            return Result(false, null, 0, "${t.javaClass.simpleName}: ${t.message ?: "no message"}")
        }
    }

    /** Loads [relative] back out of [root] and reports whether it is usable. */
    fun validate(root: File, relative: String): Result {
        val file = File(root, relative)
        if (!file.isFile) {
            // Name what is actually there: "scene missing" alone is impossible to act on.
            val present = File(root, "Scenes").listFiles()?.joinToString(", ") { it.name } ?: "<no Scenes folder>"
            return Result(
                false, relative, 0,
                "Missing scene file $relative (looked in ${file.absolutePath}; Scenes has: $present)"
            )
        }
        return runCatching {
            val scene = Scene.fromJson(JSONObject(file.readText()))
            val hasCamera = scene.getMainCamera() != null
            Result(
                ok = true,
                scenePath = relative,
                entityCount = scene.world.entityCount(),
                warning = if (hasCamera) null else "Scene has no camera; the view may be blank"
            )
        }.onFailure { Logger.e("Scene $relative failed to load", it) }
            .getOrElse { Result(false, relative, 0, "Scene $relative is corrupt: ${it.message}") }
    }

    /**
     * Writes [scene] as pretty JSON. Returns null on success, or the reason it failed.
     *
     * The write is staged (temp file in the same directory, size-checked, then
     * renamed over the target) and read back afterwards. A plain `writeText` that
     * silently produces nothing is possible on Android — a scene that "saves" but
     * leaves no file is exactly what made a freshly created project unopenable — so
     * success is defined as "the bytes are there and parse", not "no exception".
     */
    fun writeScene(root: File, relative: String, scene: Scene): String? {
        return try {
            val file = File(root, relative)
            val parent = file.parentFile ?: return "no parent directory for $relative"
            if (!FileUtils.ensureDirectory(parent)) return "could not create ${parent.absolutePath}"

            val json = try {
                scene.toJson().toString(2)
            } catch (t: Throwable) {
                // Android's org.json rejects non-finite numbers; say so plainly.
                return "scene could not be serialized (${t.javaClass.simpleName}: ${t.message})"
            }
            if (json.isBlank()) return "scene serialized to an empty document"

            val bytes = json.toByteArray(Charsets.UTF_8)
            val staged = File(parent, ".${file.name}.tmp")
            staged.writeBytes(bytes)
            if (staged.length() != bytes.size.toLong()) {
                staged.delete()
                return "short write (${staged.length()} of ${bytes.size} bytes)"
            }
            // Rename over the target so a crash mid-save cannot leave half a scene.
            file.delete()
            if (!staged.renameTo(file)) {
                staged.delete()
                return "could not move the staged scene into place at ${file.absolutePath}"
            }
            if (!file.isFile || file.length() == 0L) return "scene file vanished after writing"
            val reloaded = runCatching { Scene.fromJson(JSONObject(file.readText())) }.getOrNull()
            if (reloaded == null) return "scene file written but could not be read back"
            null
        } catch (t: Throwable) {
            Logger.e("writeScene $relative failed", t)
            "${t.javaClass.simpleName}: ${t.message ?: "no message"}"
        }
    }

    /**
     * A minimal but usable scene: camera plus a lit background. Used when the
     * requested template cannot be built, so "New Project" still gives a scene
     * to edit instead of an empty folder.
     */
    fun fallbackScene(): Scene {
        val background = Color(0.075f, 0.086f, 0.12f, 1f)
        val scene = Scene("Main")
        scene.backgroundColor = background
        val cam = scene.createEntity("Main Camera", Vec2(0f, 1f))
        cam.addComponent<CameraComponent>().apply {
            isMain = true
            orthographicSize = 6f
            this.backgroundColor = background
        }
        scene.cameraEntityId = cam.id
        scene.isDirty = false
        return scene
    }

    /**
     * Deletes project folders that have neither settings nor a scene: the remains
     * of a creation that was interrupted by a crash, a force-stop or a full disk.
     * Without this, such a folder shows up in the dashboard and fails to open.
     */
    fun cleanupBroken(base: File): List<String> {
        val removed = mutableListOf<String>()
        val candidates = base.listFiles { file -> file.isDirectory } ?: return removed
        for (dir in candidates) {
            val hasSettings = File(dir, SETTINGS_FILE).isFile
            val scenes = File(dir, "Scenes").listFiles()?.count { it.isFile } ?: 0
            if (!hasSettings && scenes == 0) {
                if (FileUtils.deleteRecursive(dir)) removed.add(dir.name)
            }
        }
        return removed
    }

    /** Copies every file from [source] into [target]. Returns false on the first failure. */
    fun duplicate(source: File, target: File): Boolean {
        return runCatching {
            if (!source.isDirectory) return false
            if (!ensureStructure(target)) return false
            source.walkTopDown().filter { it.isFile }.forEach { file ->
                val relative = file.relativeTo(source).path
                val copy = File(target, relative)
                copy.parentFile?.let { FileUtils.ensureDirectory(it) }
                if (!FileUtils.copy(file, copy)) throw java.io.IOException("copy failed: $relative")
            }
            true
        }.onFailure { Logger.e("Project duplication failed", it) }.getOrDefault(false)
    }
}
