package com.pix2d.editor

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.pix2d.engine.components.Transform
import com.pix2d.engine.core.Engine
import com.pix2d.engine.core.Time
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.math.Color as EngineColor
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.scene.Scene
import com.pix2d.engine.scripting.HealthScript
import com.pix2d.engine.scripting.ScriptHolder
import com.pix2d.engine.utils.FileUtils
import com.pix2d.editor.core.EditorHost
import com.pix2d.editor.gizmo.Gizmo
import com.pix2d.editor.gizmo.GizmoMode
import com.pix2d.editor.project.Project
import com.pix2d.editor.project.ProjectAsset
import com.pix2d.editor.ui.EditorLayout
import com.pix2d.editor.ui.Theme
import com.pix2d.editor.undo.CreateEntityCommand
import com.pix2d.editor.undo.DeleteEntityCommand
import com.pix2d.editor.undo.DragTransformCommand
import com.pix2d.editor.undo.EditorCommand
import com.pix2d.editor.undo.RenameEntityCommand
import com.pix2d.editor.undo.UndoManager
import java.io.File

/**
 * The Pix2D Maker. This is the main editor: project browser, scene hierarchy,
 * GL scene view with gizmos, full property inspector, assets, undo/redo,
 * play-in-editor and one tap export/run.
 */
class EditorActivity : AppCompatActivity() {

    private lateinit var engine: Engine
    private lateinit var layout: EditorLayout
    private lateinit var project: Project
    private var currentScene: Scene? = null
    private var selectedEntityId: Int = -1
    private val undoManager = UndoManager()
    private var isPlaying: Boolean = false
    private var dragCommand: DragTransformCommand? = null
    private var paintTileId: Int = 1
    private var pendingSpriteTarget: ((String) -> Unit)? = null

    private val importSpriteRequest = 4001
    private val importAudioRequest = 4002

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindow()
        engine = Engine.get(this)
        engine.isEditorMode = true

        // Last line of defence for this screen: whatever happens below, the Maker
        // opens (worst case into its project browser) instead of the process dying.
        runCatching { startUp() }.onFailure {
            Log.e(TAG, "Maker failed to start", it)
            com.pix2d.editor.core.CrashGuard.record(this, "Maker startup", it)
            runCatching { showProjectBrowser() }
        }
    }

    private fun startUp() {
        val projectPath = intent.getStringExtra(EditorHost.EXTRA_PROJECT_PATH)
        val opened = if (projectPath != null) {
            runCatching { Project.open(File(projectPath)) }
                .onFailure { Log.e(TAG, "Could not open $projectPath", it) }
                .getOrNull()
        } else null

        if (opened != null) {
            // Opening the Maker is the step right after "create project": if it
            // fails, show what happened and fall back to the project browser
            // rather than letting the exception kill the app.
            val failure = runCatching {
                project = opened
                openProject(project, intent.getStringExtra(EditorHost.EXTRA_SCENE_PATH))
            }.exceptionOrNull()
            if (failure != null) {
                Log.e(TAG, "Opening project failed", failure)
                showStartupFailure(opened, failure)
            }
        } else {
            showProjectBrowser()
        }
    }

    /** Non-fatal startup error screen: the project browser stays reachable. */
    private fun showStartupFailure(proj: Project, failure: Throwable) {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.BACKGROUND)
            setPadding(Theme.dp(this@EditorActivity, 20f), Theme.dp(this@EditorActivity, 20f),
                Theme.dp(this@EditorActivity, 20f), Theme.dp(this@EditorActivity, 20f))
        }
        column.addView(TextView(this).apply {
            text = "Could not open ${proj.name}"
            setTextColor(Theme.TEXT)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
        })
        column.addView(TextView(this).apply {
            text = "${failure.javaClass.simpleName}: ${failure.message ?: "no message"}\n\n" +
                "The project folder is intact. You can retry, or pick another project."
            setTextColor(Theme.TEXT_DIM)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, Theme.dp(this@EditorActivity, 10f), 0, Theme.dp(this@EditorActivity, 16f))
        })
        column.addView(Theme.actionButton(this, "Retry", true, Theme.ACCENT) {
            val retry = runCatching { openProject(proj, null) }.exceptionOrNull()
            if (retry != null) {
                com.pix2d.editor.core.CrashGuard.record(this, "Editor retry", retry)
                Toast.makeText(this, "Still failing: ${retry.message}", Toast.LENGTH_LONG).show()
            }
        }, LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            Theme.dp(this@EditorActivity, 42f)))
        column.addView(Theme.actionButton(this, "Project browser") { showProjectBrowser() },
            LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                Theme.dp(this@EditorActivity, 42f)).apply { topMargin = Theme.dp(this@EditorActivity, 8f) })
        setContentView(column)
    }

    /**
     * Window chrome only — deliberately unable to throw.
     *
     * Status-bar theming is cosmetic, but `window.insetsController` / `decorView` can
     * throw on some OEM builds and on a window that is not attached yet (a null
     * `mDecor`). Letting that propagate out of onCreate killed the editor before it
     * drew a single frame, which the user saw as "Pix2D keeps stopping" right after
     * creating a project. Every call here is guarded instead.
     */
    private fun setupWindow() {
        runCatching {
            window.statusBarColor = Theme.BACKGROUND
            window.navigationBarColor = Theme.BACKGROUND
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.insetsController?.setSystemBarsAppearance(
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS.inv(),
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                )
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = 0
            }
        }
        runCatching {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    // ============================================================ PROJECT

    private fun showProjectBrowser() {
        val browser = com.pix2d.editor.ui.ProjectBrowserView(this)
        browser.onProjectOpened = { proj -> openProject(proj, null) }
        browser.onProjectCreated = { proj -> openProject(proj, null) }
        setContentView(browser)
    }

    private fun openProject(proj: Project, scenePath: String?) {
        project = proj
        proj.ensureStructure()
        engine.assets.setProjectRoot(proj.root)
        proj.textureProvider = { path -> engine.assets.loadTexture(path) }
        engine.settings = proj.settings
        engine.isEditorMode = true

        val targetScene = scenePath ?: proj.settings.startScene
        val scene = proj.loadScene(targetScene)
            ?: proj.sceneFiles().firstOrNull()?.let { proj.loadScene(it.relativePath) }
            ?: Scene("Main").also { proj.saveScene("Scenes/Main.scene", it) }

        buildEditorUi()
        loadScene(scene)
        // Preloading happens on the GL thread, where textures belong. Doing it here
        // (main thread) touches GL before the surface exists and can kill the app.
        layout.viewport.queueEvent {
            runCatching { engine.assets.preloadProjectTextures() }
                .onFailure { Log.e(TAG, "Texture preload failed", it) }
            runCatching { engine.assets.preloadProjectAudio() }
                .onFailure { Log.e(TAG, "Audio preload failed", it) }
        }

        layout.log("Project opened: ${proj.name}")
        layout.log("Scene: ${scene.filePath.ifBlank { scene.name }}  (${scene.world.entityCount()} entities)")

        if (intent.getBooleanExtra(EditorHost.EXTRA_PLAY_IMMEDIATELY, false)) {
            layout.post { startPlayMode() }
        }
    }

    /** The project currently open in the Maker, or null when showing the browser. */
    fun openProjectOrNull(): Project? = if (this::project.isInitialized) project else null

    /** Path of the scene currently open in the Maker, for hosts and tests. */
    fun currentScenePath(): String? = currentScene?.filePath

    private fun buildEditorUi() {
        layout = EditorLayout(this, engine)
        setContentView(layout)

        layout.toolbar.onMenu = { showMainMenu() }
        layout.toolbar.onUndo = { performUndo() }
        layout.toolbar.onRedo = { performRedo() }
        layout.toolbar.onPlay = { startPlayMode() }
        layout.toolbar.onPause = { togglePause() }
        layout.toolbar.onStop = { stopPlayMode() }
        layout.toolbar.onGizmoMode = { mode ->
            layout.gizmo.mode = mode
            layout.viewport.interactionMode = when (mode) {
                GizmoMode.TRANSLATE -> com.pix2d.editor.ui.EditorViewport.InteractionMode.MOVE
                GizmoMode.ROTATE -> com.pix2d.editor.ui.EditorViewport.InteractionMode.ROTATE
                GizmoMode.SCALE -> com.pix2d.editor.ui.EditorViewport.InteractionMode.SCALE
                GizmoMode.RECT -> com.pix2d.editor.ui.EditorViewport.InteractionMode.SELECT
            }
            layout.setModePill(layout.gizmo.label())
            layout.setStatus("${layout.gizmo.label()} tool")
        }
        layout.toolbar.onToggleSnap = { enabled ->
            layout.gizmo.snapEnabled = enabled
            layout.setStatus(if (enabled) "Snap on (${layout.gizmo.snapStep})" else "Snap off")
        }
        layout.toolbar.onSceneNameClick = { showSceneMenu() }
        layout.toolbar.onFrame = {
            engine.frameAll()
            layout.viewport.refresh()
        }
        layout.toolbar.onZoomIn = { engine.zoomEditorCamera(1.25f); layout.viewport.refresh(); layout.updateZoomBadge() }
        layout.toolbar.onZoomOut = { engine.zoomEditorCamera(0.8f); layout.viewport.refresh(); layout.updateZoomBadge() }
        layout.toolbar.onSave = { saveCurrentScene() }
        layout.toolbar.onBuildApk = { showBuildSheet() }
        layout.toolbar.onTilePaint = { pickTileBrush() }

        undoManager.onChanged = {
            layout.toolbar.setUndoState(undoManager.canUndo, undoManager.canRedo)
        }

        // ---- viewport wiring
        layout.viewport.onSelectionChanged = { id ->
            selectedEntityId = id
            engine.selectedEntityId = id
            val entity = currentScene?.world?.entities?.firstOrNull { it.id == id }
            layout.inspector.setEntity(entity)
            layout.hierarchy.setSelectedId(id)
            layout.statusBar.setStatus(entity?.let { "Selected ${it.name}" } ?: "Nothing selected")
        }
        layout.viewport.onSelectionCleared = {
            selectedEntityId = -1
            layout.inspector.setEntity(null)
        }
        layout.viewport.onStatus = { message -> layout.statusBar.setStatus(message) }
        layout.viewport.onDragCommitted = { id ->
            val entity = currentScene?.world?.entities?.firstOrNull { it.id == id }
            if (entity != null) {
                val command = dragCommand
                if (command != null && command.hasChanged) {
                    command.captureCurrent()
                    undoManager.push(command)
                    layout.setStatus("${layout.gizmo.label()} applied")
                }
            }
            dragCommand = null
            layout.inspector.refresh()
            markDirty()
        }
        layout.gizmo.onDragStart = {
            val entity = currentScene?.world?.entities?.firstOrNull { it.id == selectedEntityId }
            val transform = entity?.getComponent<Transform>()
            if (transform != null) {
                dragCommand = DragTransformCommand(entity, transform.position, transform.rotation, transform.scale)
            }
        }
        layout.gizmo.onDrag = {
            layout.inspector.refresh()
            markDirty()
        }
        layout.gizmo.onStatus = { text -> layout.statusBar.setStatus(text) }
        layout.viewport.onDoubleTap = { world ->
            engine.focusEditorOn(world)
            layout.viewport.refresh()
        }
        layout.viewport.onPaintAt = { world -> paintTileAt(world) }

        // ---- hierarchy wiring
        layout.hierarchy.onCreateClicked = { type -> createEntity(type) }
        layout.hierarchy.onEntitySelected = { entity ->
            selectedEntityId = entity.id
            engine.selectedEntityId = entity.id
            layout.inspector.setEntity(entity)
            layout.statusBar.setStatus("Selected ${entity.name}")
        }
        layout.hierarchy.onEntityDeleted = { entity -> deleteEntity(entity) }
        layout.hierarchy.onEntityRenamed = { entity, newName ->
            val command = RenameEntityCommand(entity, entity.name, newName)
            undoManager.execute(command)
            layout.inspector.refresh()
            markDirty()
        }
        layout.hierarchy.onEntityVisibilityChanged = { markDirty() }

        // ---- inspector wiring
        layout.inspector.onChanged = {
            markDirty()
            layout.viewport.refresh()
        }
        layout.inspector.onStatus = { layout.setStatus(it) }
        layout.inspector.onRequestSpritePicker = { current ->
            showSpritePicker { path ->
                applySpriteToSelection(path)
            }
        }
        layout.inspector.onRequestAudioPicker = { current ->
            showAudioPicker { path ->
                applyAudioToSelection(path)
            }
        }
        layout.inspector.onRequestColorPicker = { initial, callback ->
            showColorPickerDialog(initial) { picked -> callback(picked) }
        }

        // ---- assets wiring
        layout.assets.onNewScene = { promptNewScene() }
        layout.assets.onImportSprite = { launchSpritePicker() }
        layout.assets.onImportAudio = { launchAudioPicker() }
        layout.assets.onAssetClicked = { asset ->
            layout.statusBar.setStatus("${asset.type.name.lowercase()} · ${asset.relativePath}")
        }
        layout.assets.onAssetDoubleClicked = { asset ->
            when (asset.type) {
                ProjectAsset.AssetType.SCENE -> openSceneFromAsset(asset)
                ProjectAsset.AssetType.SPRITE -> applySpriteToSelection(asset.relativePath)
                ProjectAsset.AssetType.PREFAB -> instantiatePrefabAsset(asset)
                ProjectAsset.AssetType.ANIMATION -> assignAnimationAsset(asset)
                else -> {}
            }
        }
        layout.assets.onAssetDelete = { asset ->
            confirmDeleteAsset(asset)
        }
        layout.assets.onAssetRename = { asset, newName ->
            renameAsset(asset, newName)
        }
        layout.assets.onLibraryImport = { item ->
            val installed = com.pix2d.engine.assets.AssetLibrary.install(this, project.root, item)
            if (installed != null) {
                layout.refreshAssets()
                layout.log("Imported ${item.displayName} from the starter library to $installed")
                layout.setStatus("Imported ${item.displayName}")
                if (item.category == com.pix2d.engine.assets.AssetLibrary.Item.Category.SPRITE &&
                    selectedEntityId > 0
                ) {
                    showSpritePicker { path -> applySpriteToSelection(path) }
                }
            } else {
                layout.statusBar.setError("Could not import ${item.displayName}")
            }
        }
        layout.assets.onAssetUse = { asset ->
            when (asset.type) {
                ProjectAsset.AssetType.PREFAB -> instantiatePrefabAsset(asset)
                ProjectAsset.AssetType.ANIMATION -> assignAnimationAsset(asset)
                ProjectAsset.AssetType.SPRITE -> applySpriteToSelection(asset.relativePath)
                else -> {}
            }
        }

        layout.toolbar.setUndoState(false, false)
    }

    // ============================================================== SCENES

    private fun loadScene(scene: Scene) {
        currentScene = scene
        engine.setScene(scene)
        engine.isEditorMode = true
        if (engine.isPlaying) stopPlayMode()
        SceneSwitcher.setActive(scene)
        layout.hierarchy.bindScene(scene)
        layout.hierarchy.setSelectedId(-1)
        layout.inspector.scene = scene
        layout.inspector.setEntity(null)
        layout.assets.bindProject(project)
        layout.toolbar.setSceneName(scene.filePath.ifBlank { scene.name })
        layout.toolbar.setDirty(scene.isDirty)
        selectedEntityId = -1
        undoManager.clear()

        val camera = scene.getMainCamera()
        if (camera != null) engine.focusEditorOn(camera.transform.worldPosition)
        layout.viewport.refresh()
        layout.updateZoomBadge()
    }

    private fun saveCurrentScene(): Boolean {
        val scene = currentScene ?: return false
        val path = scene.filePath.ifBlank { "Scenes/${scene.name}.scene" }
        val success = project.saveScene(path, scene)
        if (success) {
            layout.toolbar.setDirty(false)
            layout.setStatus("Saved ${path.substringAfterLast('/')}")
            layout.log("Saved $path")
        } else {
            Toast.makeText(this, "Save failed", Toast.LENGTH_SHORT).show()
            layout.log("ERR save failed for $path")
        }
        return success
    }

    private fun markDirty() {
        currentScene?.isDirty = true
        layout.toolbar.setDirty(true)
        layout.viewport.refresh()
    }

    private fun openSceneFromAsset(asset: ProjectAsset) {
        if (currentScene?.isDirty == true) {
            AlertDialog.Builder(this)
                .setTitle("Unsaved changes")
                .setMessage("Save ${currentScene?.name} before opening another scene?")
                .setPositiveButton("Save & Open") { _, _ ->
                    saveCurrentScene()
                    doOpenScene(asset)
                }
                .setNegativeButton("Discard") { _, _ -> doOpenScene(asset) }
                .setNeutralButton("Cancel", null)
                .show()
        } else doOpenScene(asset)
    }

    private fun doOpenScene(asset: ProjectAsset) {
        val scene = project.loadScene(asset.relativePath) ?: run {
            Toast.makeText(this, "Could not load scene", Toast.LENGTH_SHORT).show()
            return
        }
        stopPlayMode()
        loadScene(scene)
        layout.log("Opened ${asset.relativePath}")
    }

    private fun promptNewScene() {
        val input = EditText(this).apply {
            hint = "Level 2"
            setTextColor(Theme.TEXT)
            setHintTextColor(Theme.TEXT_FAINT)
            setPadding(Theme.dp(this@EditorActivity, 12f), Theme.dp(this@EditorActivity, 8f), Theme.dp(this@EditorActivity, 12f), Theme.dp(this@EditorActivity, 8f))
        }
        AlertDialog.Builder(this)
            .setTitle("New Scene")
            .setView(input)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim().ifBlank { "New Scene" }
                val path = project.createSceneFile(name)
                val scene = Scene(name)
                scene.filePath = path
                project.saveScene(path, scene)
                loadScene(scene)
                layout.assets.refresh()
                layout.log("Created $path")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSceneMenu() {
        val scenes = project.sceneFiles()
        val names = scenes.map { it.displayName }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Scenes")
            .setItems(names) { _, which -> openSceneFromAsset(scenes[which]) }
            .setNeutralButton("New Scene") { _, _ -> promptNewScene() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ============================================================== ENTITIES

    private fun createEntity(type: String) {
        val scene = currentScene ?: return
        val position = engine.screenToEditorWorld(Vec2(engine.viewportWidth / 2f, engine.viewportHeight / 2f))
        val entity: Entity = when (type) {
            "Camera" -> scene.createCamera(scene.uniqueName("Camera"), position)
            "Sprite" -> scene.createSprite(scene.uniqueName("Sprite"), position, Vec2(1f, 1f))
            "Shape" -> scene.createShape(scene.uniqueName("Shape"), com.pix2d.engine.components.ShapeRenderer.Shape.RECT,
                position, Vec2(1f, 1f), EngineColor(0.4f, 0.7f, 1f, 1f))
            "Physics" -> scene.createPhysicsBody(scene.uniqueName("Physics Object"), position, Vec2(1f, 1f))
            "Particles" -> scene.createParticleSystem(scene.uniqueName("Particles"), position)
            "Tilemap" -> scene.createTilemap(scene.uniqueName("Tilemap"), position)
            "Light" -> scene.createLight(scene.uniqueName("Light"), position)
            "Canvas" -> scene.createCanvas(scene.uniqueName("Canvas"))
            "Audio" -> scene.createSound(scene.uniqueName("Audio"))
            "Text" -> scene.createText(scene.uniqueName("Text"), "Text", position)
            "Player" -> scene.createPlayer(Vec2(0f, 0f))
            else -> scene.createEntity(scene.uniqueName("GameObject"), position)
        }
        undoManager.execute(CreateEntityCommand(scene, entity) { selected ->
            selectedEntityId = selected?.id ?: -1
            engine.selectedEntityId = selectedEntityId
            layout.inspector.setEntity(selected)
            layout.hierarchy.setSelectedId(selectedEntityId)
        })
        layout.hierarchy.rebuild()
        layout.inspector.setEntity(entity)
        layout.hierarchy.setSelectedId(entity.id)
        layout.viewport.refresh()
        markDirty()
        layout.log("Created ${entity.name}")
    }

    private fun deleteEntity(entity: Entity) {
        val scene = currentScene ?: return
        undoManager.execute(DeleteEntityCommand(scene, entity))
        if (selectedEntityId == entity.id) {
            selectedEntityId = -1
            engine.selectedEntityId = -1
            layout.inspector.setEntity(null)
        }
        layout.hierarchy.rebuild()
        layout.viewport.refresh()
        markDirty()
        layout.log("Deleted ${entity.name}")
    }

    private fun duplicateSelection() {
        val scene = currentScene ?: return
        val entity = scene.world.entities.firstOrNull { it.id == selectedEntityId } ?: return
        val copy = scene.duplicateEntity(entity)
        layout.hierarchy.rebuild()
        layout.inspector.setEntity(copy)
        selectedEntityId = copy.id
        engine.selectedEntityId = copy.id
        layout.hierarchy.setSelectedId(copy.id)
        markDirty()
        layout.log("Duplicated ${entity.name}")
    }

    private fun performUndo() {
        val label = undoManager.undo()
        if (label != null) {
            layout.hierarchy.rebuild()
            layout.inspector.refresh()
            layout.viewport.refresh()
            layout.setStatus("Undo: $label")
        }
    }

    private fun performRedo() {
        val label = undoManager.redo()
        if (label != null) {
            layout.hierarchy.rebuild()
            layout.inspector.refresh()
            layout.viewport.refresh()
            layout.setStatus("Redo: $label")
        }
    }


    // ====================================================== TILE PAINT MODE

    /**
     * Paint mode: dragging on the scene view stamps the selected tile id into
     * the selected entity's [Tilemap]. Enables quick level blocking on a phone.
     */
    private fun paintTileAt(world: Vec2) {
        val scene = currentScene ?: return
        val entity = scene.world.entities.firstOrNull { it.id == selectedEntityId } ?: return
        val tilemap = entity.getComponent<com.pix2d.engine.components.Tilemap>() ?: return
        val transform = entity.getComponent<Transform>() ?: return
        val local = world - transform.worldPosition
        val cellX = kotlin.math.floor(local.x / tilemap.tileSize.x.coerceAtLeast(0.0001f)).toInt()
        val cellY = kotlin.math.floor(local.y / tilemap.tileSize.y.coerceAtLeast(0.0001f)).toInt()
        val previous = tilemap.getTile(cellX, cellY)
        if (previous == paintTileId) return
        tilemap.setTile(cellX, cellY, paintTileId)
        undoManager.push(object : EditorCommand {
            override val label: String = "Paint Tile"
            override fun execute() = tilemap.setTile(cellX, cellY, paintTileId)
            override fun undo() = tilemap.setTile(cellX, cellY, previous)
        })
        markDirty()
        layout.viewport.refresh()
        layout.setStatus("Painted tile $paintTileId at $cellX,$cellY")
    }

    /** Lets the user choose the brush id used by paint mode. */
    private fun pickTileBrush() {
        val scene = currentScene ?: return
        val entity = scene.world.entities.firstOrNull { it.id == selectedEntityId } ?: return
        val tilemap = entity.getComponent<com.pix2d.engine.components.Tilemap>()
        if (tilemap == null) {
            toast("Select a Tilemap object first")
            return
        }
        val ids = (0..tilemap.tileCount.coerceAtMost(64)).map { it.toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Tile brush")
            .setItems(ids) { _, which ->
                paintTileId = which
                layout.viewport.interactionMode = com.pix2d.editor.ui.EditorViewport.InteractionMode.PAINT
                layout.setModePill("PAINT  #$paintTileId")
                layout.setStatus("Paint mode: tile $paintTileId. Choose Select in the toolbar to stop painting.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ============================================================= PREFABS

    /** Saves the selected entity (and children) as a reusable prefab. */
    private fun saveSelectionAsPrefab() {
        val scene = currentScene ?: return
        val entity = scene.world.entities.firstOrNull { it.id == selectedEntityId }
        if (entity == null) {
            toast("Select an object to save as a prefab")
            return
        }
        val input = EditText(this).apply {
            setText(entity.name)
            setTextColor(Theme.TEXT)
            setBackgroundColor(Theme.SURFACE_ALT)
            setPadding(Theme.dp(this@EditorActivity, 12f), Theme.dp(this@EditorActivity, 8f),
                Theme.dp(this@EditorActivity, 12f), Theme.dp(this@EditorActivity, 8f))
        }
        AlertDialog.Builder(this)
            .setTitle("Save as Prefab")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val path = project.savePrefab(input.text.toString().trim().ifBlank { entity.name }, entity)
                if (path != null) {
                    layout.refreshAssets()
                    layout.log("Prefab saved: $path")
                    layout.setStatus("Prefab saved: $path")
                } else {
                    layout.statusBar.setError("Could not save prefab")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun instantiatePrefabAsset(asset: ProjectAsset) {
        val scene = currentScene ?: return
        val entity = project.instantiatePrefab(asset.relativePath, scene, engine.getEditorCameraPosition())
        if (entity == null) {
            layout.statusBar.setError("Could not instantiate ${asset.displayName}")
            return
        }
        undoManager.execute(CreateEntityCommand(scene, entity) { id ->
            selectedEntityId = id?.id ?: -1
            engine.selectedEntityId = selectedEntityId
            layout.hierarchy.setSelectedId(selectedEntityId)
            layout.inspector.setEntity(id)
        })
        layout.hierarchy.rebuild()
        layout.viewport.refresh()
        markDirty()
        layout.log("Instantiated prefab ${asset.displayName}")
    }

    // =========================================================== ANIMATION

    /** Creates a sprite-sheet clip file from a sprite plus a grid description. */
    private fun promptNewAnimation() {
        val sprites = project.spriteFiles()
        if (sprites.isEmpty()) {
            toast("Import a sprite sheet first")
            launchSpritePicker()
            return
        }
        val names = sprites.map { it.displayName }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Animation source sheet")
            .setItems(names) { _, which ->
                promptAnimationGrid(sprites[which].relativePath, sprites[which].displayName)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun promptAnimationGrid(spritePath: String, clipName: String) {
        var columns = 4
        var rows = 1
        var framerate = 12f
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Theme.dp(this@EditorActivity, 12f), Theme.dp(this@EditorActivity, 8f),
                Theme.dp(this@EditorActivity, 12f), Theme.dp(this@EditorActivity, 8f))
        }
        column.addView(Theme.propertyRow(this, "Name", clipName, false) { })
        column.addView(Theme.propertyRow(this, "Columns", columns.toString()) { it.toIntOrNull()?.let { v -> columns = v.coerceAtLeast(1) } })
        column.addView(Theme.propertyRow(this, "Rows", rows.toString()) { it.toIntOrNull()?.let { v -> rows = v.coerceAtLeast(1) } })
        column.addView(Theme.sliderRow(this, "Framerate", framerate, 1f, 30f) { framerate = it })
        AlertDialog.Builder(this)
            .setTitle("New Animation Clip")
            .setView(column)
            .setPositiveButton("Create") { _, _ ->
                val path = project.saveAnimationClip(clipName, spritePath, columns, rows, framerate, 0, columns * rows, true)
                if (path != null) {
                    layout.refreshAssets()
                    layout.log("Animation created: $path (${columns}x$rows @ ${framerate.toInt()}fps)")
                    assignAnimationAsset(ProjectAsset("$clipName.anim", path, ProjectAsset.AssetType.ANIMATION))
                } else {
                    layout.statusBar.setError("Could not create animation")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Loads a .anim asset and attaches it to the selected sprite as an Animator. */
    private fun assignAnimationAsset(asset: ProjectAsset) {
        val scene = currentScene ?: return
        val entity = scene.world.entities.firstOrNull { it.id == selectedEntityId }
        if (entity == null) {
            toast("Select an object first")
            return
        }
        // Read the sheet path out of the .anim file so we can bind the sprite too.
        val sheetPath = try {
            org.json.JSONObject(File(project.root, asset.relativePath).readText()).optString("sprite", "")
        } catch (e: Exception) {
            ""
        }
        if (sheetPath.isNotBlank()) {
            val renderer = entity.getComponent<com.pix2d.engine.components.SpriteRenderer>() ?: entity.addComponent()
            val texture = engine.assets.loadTexture(sheetPath)
            val sprite = renderer.sprite ?: com.pix2d.engine.components.Sprite()
            sprite.texturePath = sheetPath
            sprite.texture = texture
            renderer.sprite = sprite
        }
        val clip = project.loadAnimationClip(asset.relativePath, null)
        if (clip == null) {
            layout.statusBar.setError("Missing sprite sheet for ${asset.displayName}")
            return
        }
        val animator = entity.getComponent<com.pix2d.engine.components.Animator>()
            ?: entity.addComponent<com.pix2d.engine.components.Animator>()
        animator.addClip(clip)
        animator.play(clip)
        layout.inspector.refresh()
        markDirty()
        layout.log("Playing clip ${clip.name} on ${entity.name} (${clip.frames.size} frames)")
    }

    // ============================================================== BUILD

    /**
     * Build/export sheet. Pix2D runs games directly from the project folder;
     * this gathers the artifacts a project needs to be shipped or moved.
     */
    private fun showBuildSheet() {
        val options = arrayOf(
            "Save Scene",
            "Save Project Settings",
            "Export Project Folder",
            "Create Game Package (.pix2d.zip)",
            "Play in Fullscreen",
            "Package Info"
        )
        AlertDialog.Builder(this)
            .setTitle("Build & Run")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> saveCurrentScene()
                    1 -> { project.saveSettings(); layout.log("Project settings saved"); toast("Settings saved") }
                    2 -> {
                        val copy = project.exportCopy(this)
                        layout.log("Project exported: ${copy.absolutePath}")
                        toast("Exported to ${copy.name}")
                    }
                    3 -> exportGamePackage()
                    4 -> launchPlayer()
                    5 -> showPackageInfo()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun exportGamePackage() {
        Thread {
            val result = project.exportGamePackage(this)
            runOnUiThread {
                if (result != null) {
                    layout.log("Game package: ${result.absolutePath} (${FileUtils.formatSize(result.length())})")
                    toast("Package: ${result.name}")
                } else {
                    layout.statusBar.setError("Package export failed")
                }
            }
        }.start()
    }

    private fun showPackageInfo() {
        val scenes = project.sceneFiles().size
        val sprites = project.spriteFiles().size
        val audio = project.audioFiles().size
        val prefabs = project.prefabFiles().size
        val animations = project.animationFilesList().size
        val message = buildString {
            appendLine("Project: ${project.name}")
            appendLine("Package: ${project.settings.packageId}")
            appendLine("Start scene: ${project.settings.startScene}")
            appendLine()
            appendLine("Scenes     $scenes")
            appendLine("Sprites    $sprites")
            appendLine("Audio      $audio")
            appendLine("Prefabs    $prefabs")
            appendLine("Animations $animations")
            appendLine()
            appendLine("Size: ${FileUtils.formatSize(project.totalSize())}")
            appendLine("Path: ${project.root.absolutePath}")
        }
        AlertDialog.Builder(this)
            .setTitle("Package Info")
            .setMessage(message)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun launchPlayer() {
        saveCurrentScene()
        // The editor module must not depend on :app, so the runtime activity is
        // addressed by component name inside the same application package.
        val intent = Intent().apply {
            setClassName(packageName, com.pix2d.engine.core.RuntimeContract.PLAYER_ACTIVITY)
            putExtra(com.pix2d.engine.core.RuntimeContract.EXTRA_PROJECT_PATH, project.root.absolutePath)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            layout.statusBar.setError("Player unavailable: ${e.message}")
        }
    }

    // ============================================================ PLAY MODE

    private fun startPlayMode() {
        val scene = currentScene ?: return
        val failure = runCatching { engine.play() }.exceptionOrNull()
        if (failure != null) {
            // A scene that cannot enter play mode must not take the editor down.
            com.pix2d.editor.core.CrashGuard.record(this, "Play mode", failure)
            layout.statusBar.setError("Could not start play mode: ${failure.message}")
            return
        }
        isPlaying = true
        layout.toolbar.setPlaying(true)
        layout.viewport.isPlayingView = true
        layout.viewport.enableGizmo = false
        layout.viewport.renderMode = android.opengl.GLSurfaceView.RENDERMODE_CONTINUOUSLY
        layout.setStatus("Playing — touch the scene to control your game")
        layout.log("Play mode started")
    }

    private fun togglePause() {
        if (!isPlaying) return
        if (engine.isPaused) {
            engine.resume()
            layout.setStatus("Resumed")
        } else {
            engine.pause()
            layout.setStatus("Paused")
        }
        layout.toolbar.setPlaying(true, engine.isPaused)
    }

    private fun stopPlayMode() {
        if (!isPlaying) return
        runCatching { engine.stop() }.onFailure {
            com.pix2d.editor.core.CrashGuard.record(this, "Stop play mode", it)
        }
        isPlaying = false
        layout.toolbar.setPlaying(false)
        layout.viewport.isPlayingView = false
        layout.viewport.enableGizmo = true
        layout.viewport.renderMode = android.opengl.GLSurfaceView.RENDERMODE_WHEN_DIRTY
        currentScene?.let {
            engine.setScene(it)
            layout.hierarchy.bindScene(it)
            layout.hierarchy.rebuild()
            layout.inspector.scene = it
        }
        layout.viewport.refresh()
        layout.setStatus("Stopped")
        layout.log("Play mode stopped")
    }

    // =============================================================== ASSETS

    private fun launchSpritePicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
        intent.type = "image/*"
        startActivityForResult(intent, importSpriteRequest)
    }

    private fun launchAudioPicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
        intent.type = "audio/*"
        startActivityForResult(intent, importAudioRequest)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != Activity.RESULT_OK || data?.data == null) return
        val uri = data.data!!
        when (requestCode) {
            importSpriteRequest -> importSpriteFromUri(uri)
            importAudioRequest -> importAudioFromUri(uri)
        }
    }

    private fun importSpriteFromUri(uri: Uri) {
        try {
            val input = contentResolver.openInputStream(uri) ?: return
            val bitmap = BitmapFactory.decodeStream(input)
            input.close()
            if (bitmap == null) { toast("Could not read image"); return }
            val name = "sprite_${FileUtils.timestamp()}"
            val path = engine.assets.importSprite(bitmap, name)
            bitmap.recycle()
            if (path != null) {
                engine.assets.loadTexture(path)
                layout.assets.refresh()
                layout.log("Imported $path")
                toast("Imported $path")
            } else toast("Import failed")
        } catch (e: Exception) {
            Log.e(TAG, "importSprite", e)
            toast("Import failed: ${e.message}")
        }
    }

    private fun importAudioFromUri(uri: Uri) {
        try {
            val input = contentResolver.openInputStream(uri) ?: return
            val bytes = input.readBytes()
            input.close()
            val dir = project.audioDir
            FileUtils.ensureDirectory(dir)
            val file = FileUtils.uniqueFile(dir, "sound_${FileUtils.timestamp()}", "wav")
            file.writeBytes(bytes)
            val clip = com.pix2d.engine.audio.AudioClip.fromWav(file.nameWithoutExtension, bytes)
            if (clip != null) {
                engine.audio.loadClip(clip)
                engine.assets.registerAudio("Audio/${file.name}", clip)
                layout.assets.refresh()
                layout.log("Imported Audio/${file.name}")
                toast("Imported audio")
            } else {
                toast("Unsupported audio format (WAV 16-bit PCM required)")
            }
        } catch (e: Exception) {
            Log.e(TAG, "importAudio", e)
            toast("Import failed: ${e.message}")
        }
    }

    private fun showSpritePicker(onPicked: (String) -> Unit) {
        val sprites = project.spriteFiles()
        if (sprites.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No sprites")
                .setMessage("Import a PNG into your project first.")
                .setPositiveButton("Import") { _, _ -> launchSpritePicker() }
                .setNegativeButton("Close", null)
                .show()
            return
        }
        val names = sprites.map { it.displayName }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Select Sprite")
            .setItems(names) { _, which ->
                val path = sprites[which].relativePath
                engine.assets.loadTexture(path)
                onPicked(path)
            }
            .setNeutralButton("Import New") { _, _ -> launchSpritePicker() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAudioPicker(onPicked: (String) -> Unit) {
        val audios = project.audioFiles()
        if (audios.isEmpty()) {
            toast("No audio files. Import a WAV first.")
            launchAudioPicker()
            return
        }
        val names = audios.map { it.displayName }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Select Audio Clip")
            .setItems(names) { _, which -> onPicked(audios[which].displayName) }
            .setNeutralButton("Import New") { _, _ -> launchAudioPicker() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applySpriteToSelection(path: String) {
        val scene = currentScene ?: return
        val entity = scene.world.entities.firstOrNull { it.id == selectedEntityId } ?: return
        val renderer = entity.getComponent<com.pix2d.engine.components.SpriteRenderer>() ?: entity.addComponent()
        val texture = engine.assets.loadTexture(path)
        val sprite = renderer.sprite ?: com.pix2d.engine.components.Sprite()
        sprite.texturePath = path
        sprite.texture = texture
        if (texture != null && sprite.pixelsPerUnit > 0f) {
            renderer.size = Vec2(texture.width / sprite.pixelsPerUnit, texture.height / sprite.pixelsPerUnit)
        }
        renderer.sprite = sprite
        layout.inspector.refresh()
        markDirty()
        layout.log("Assigned $path to ${entity.name}")
    }

    private fun applyAudioToSelection(clipName: String) {
        val scene = currentScene ?: return
        val entity = scene.world.entities.firstOrNull { it.id == selectedEntityId } ?: return
        val source = entity.getComponent<com.pix2d.engine.components.AudioSource>() ?: entity.addComponent()
        source.clipName = clipName
        layout.inspector.refresh()
        markDirty()
    }

    private fun renameAsset(asset: ProjectAsset, newName: String) {
        if (asset.type == ProjectAsset.AssetType.SCENE) {
            val newPath = project.renameScene(asset.relativePath, newName)
            if (newPath != null) {
                if (currentScene?.filePath == asset.relativePath) currentScene?.filePath = newPath
                layout.toolbar.setSceneName(currentScene?.filePath ?: newPath)
                layout.assets.refresh()
                layout.log("Renamed scene to $newPath")
            }
        } else {
            val source = File(project.root, asset.relativePath)
            val targetDir = source.parentFile
            val extension = source.extension
            val target = File(targetDir, "${Project.sanitize(newName)}.$extension")
            if (source.renameTo(target)) {
                layout.assets.refresh()
                layout.log("Renamed ${asset.name} to ${target.name}")
            }
        }
    }

    private fun confirmDeleteAsset(asset: ProjectAsset) {
        AlertDialog.Builder(this)
            .setTitle("Delete asset?")
            .setMessage(asset.relativePath)
            .setPositiveButton("Delete") { _, _ ->
                if (project.deleteAsset(asset.relativePath)) {
                    layout.assets.refresh()
                    layout.log("Deleted ${asset.relativePath}")
                    toast("Deleted ${asset.name}")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ============================================================== DIALOGS

    private fun showColorPickerDialog(initial: EngineColor, onPicked: (EngineColor) -> Unit) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Theme.dp(this@EditorActivity, 16f), Theme.dp(this@EditorActivity, 12f),
                Theme.dp(this@EditorActivity, 16f), Theme.dp(this@EditorActivity, 12f))
        }
        var red = (initial.r.coerceIn(0f, 1f) * 255).toInt()
        var green = (initial.g.coerceIn(0f, 1f) * 255).toInt()
        var blue = (initial.b.coerceIn(0f, 1f) * 255).toInt()
        var alpha = (initial.a.coerceIn(0f, 1f) * 255).toInt()

        val preview = View(this).apply {
            setBackgroundColor(Color.argb(alpha, red, green, blue))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Theme.dp(this@EditorActivity, 48f))
        }
        container.addView(preview)

        fun sync() { preview.setBackgroundColor(Color.argb(alpha, red, green, blue)) }

        container.addView(Theme.sliderRow(this, "Red", red.toFloat(), 0f, 255f) { red = it.toInt(); sync() })
        container.addView(Theme.sliderRow(this, "Green", green.toFloat(), 0f, 255f) { green = it.toInt(); sync() })
        container.addView(Theme.sliderRow(this, "Blue", blue.toFloat(), 0f, 255f) { blue = it.toInt(); sync() })
        container.addView(Theme.sliderRow(this, "Alpha", alpha.toFloat(), 0f, 255f) { alpha = it.toInt(); sync() })

        AlertDialog.Builder(this)
            .setTitle("Color")
            .setView(container)
            .setPositiveButton("Apply") { _, _ ->
                onPicked(EngineColor(red / 255f, green / 255f, blue / 255f, alpha / 255f))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showMainMenu() {
        val options = arrayOf(
            "Save Scene",
            "Save Project Settings",
            "New Scene",
            "Duplicate Selection",
            "Toggle Grid",
            "Toggle Colliders",
            "Toggle Lighting",
            "Frame All",
            "Project Settings",
            "Export Project Copy",
            "About Pix2D"
        )
        AlertDialog.Builder(this)
            .setTitle(project.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> saveCurrentScene()
                    1 -> { project.saveSettings(); layout.log("Project settings saved") }
                    2 -> promptNewScene()
                    3 -> duplicateSelection()
                    4 -> {
                        engine.showGrid = !engine.showGrid
                        layout.viewport.refresh()
                        layout.setStatus("Grid ${if (engine.showGrid) "on" else "off"}")
                    }
                    5 -> {
                        engine.showColliders = !engine.showColliders
                        layout.viewport.refresh()
                        layout.setStatus("Colliders ${if (engine.showColliders) "visible" else "hidden"}")
                    }
                    6 -> {
                        currentScene?.useLighting = !(currentScene?.useLighting ?: false)
                        layout.log("Lighting toggled")
                        layout.viewport.refresh()
                    }
                    7 -> { engine.frameAll(); layout.viewport.refresh() }
                    8 -> showProjectSettings()
                    9 -> {
                        val copy = project.exportCopy(this)
                        layout.log("Exported to ${copy.absolutePath}")
                        toast("Exported to ${copy.absolutePath}")
                    }
                    10 -> showAbout()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showProjectSettings() {
        val scroll = ScrollView(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Theme.dp(this@EditorActivity, 12f), Theme.dp(this@EditorActivity, 8f),
                Theme.dp(this@EditorActivity, 12f), Theme.dp(this@EditorActivity, 8f))
        }
        column.addView(Theme.propertyRow(this, "Project Name", project.settings.projectName, false) {
            project.settings.projectName = it
        })
        column.addView(Theme.propertyRow(this, "Package ID", project.settings.packageId, false) {
            project.settings.packageId = it
        })
        column.addView(Theme.propertyRow(this, "Version", project.settings.version, false) {
            project.settings.version = it
        })
        column.addView(Theme.sliderRow(this, "Default Camera Size", project.settings.defaultCameraSize, 2f, 20f) {
            project.settings.defaultCameraSize = it
        })
        column.addView(Theme.sliderRow(this, "Gravity", project.settings.gravity, -40f, 0f) {
            project.settings.gravity = it
            currentScene?.gravity = Vec2(0f, it)
            engine.physics?.gravity = Vec2(0f, it)
        })
        column.addView(Theme.toggleRow(this, "Show FPS", project.settings.showFps) {
            project.settings.showFps = it
            engine.showFpsOverlay = it
        })
        column.addView(Theme.toggleRow(this, "Pixel Perfect", project.settings.pixelPerfect) {
            project.settings.pixelPerfect = it
        })
        scroll.addView(column)
        AlertDialog.Builder(this)
            .setTitle("Project Settings")
            .setView(scroll)
            .setPositiveButton("Save") { _, _ ->
                project.saveSettings()
                layout.log("Project settings updated")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("Pix2D Maker ${com.pix2d.engine.core.BuildInfo.VERSION}")
            .setMessage(
                "Pix2D is a complete 2D game engine and editor built for Android.\n\n" +
                    "• OpenGL ES 3.0 renderer with batched sprites, shapes, particles and lights\n" +
                    "• Entity/component scene system with prefab-ready serialization\n" +
                    "• 2D physics: rigidbodies, colliders, triggers, raycasts\n" +
                    "• Scriptable gameplay with a built-in script library\n" +
                    "• Full editor: hierarchy, inspector, assets, gizmos, undo/redo, play in editor\n\n" +
                    "Build games directly on your phone or tablet."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    // ============================================================ LIFECYCLE

    override fun onResume() {
        super.onResume()
        if (this::layout.isInitialized) {
            layout.viewport.onResume()
            layout.viewport.refresh()
            layout.toolbar.setFps(engine.getFps())
        }
    }

    override fun onPause() {
        runCatching { if (this::layout.isInitialized) layout.viewport.onPause() }
        if (currentScene?.isDirty == true) {
            runCatching { saveCurrentScene() }.onFailure {
                com.pix2d.editor.core.CrashGuard.record(this, "Autosave", it)
            }
        }
        super.onPause()
    }

    override fun onBackPressed() {
        if (isPlaying) { stopPlayMode(); return }
        if (this::layout.isInitialized && layout.isSidePanelVisible() && layout.hierarchy.parent != null) {
            // Fall through to leave the editor, no nested navigation stack.
        }
        if (currentScene?.isDirty == true) {
            AlertDialog.Builder(this)
                .setTitle("Save before leaving?")
                .setMessage("You have unsaved changes in ${currentScene?.name}.")
                .setPositiveButton("Save & Exit") { _, _ -> saveCurrentScene(); finish() }
                .setNegativeButton("Exit") { _, _ -> finish() }
                .setNeutralButton("Cancel", null)
                .show()
        } else super.onBackPressed()
    }

    override fun onDestroy() {
        if (this::layout.isInitialized) {
            engine.overlayDraw = null
            engine.requestRender = null
        }
        super.onDestroy()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    companion object {
        private const val TAG = "Pix2D/Editor"
    }
}

/** Keeps the active scene accessible from scripts and other editor screens. */
object SceneSwitcher {
    var activeScene: Scene? = null
        private set
    fun setActive(scene: Scene) { activeScene = scene }
    fun get(): Scene? = activeScene
}
