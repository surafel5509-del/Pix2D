package com.pix2d.engine.core

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import com.pix2d.engine.assets.AssetManager
import com.pix2d.engine.assets.ProjectSettings
import com.pix2d.engine.audio.AudioEngine
import com.pix2d.engine.components.Animator
import com.pix2d.engine.components.AudioSource
import com.pix2d.engine.components.BoxCollider2D
import com.pix2d.engine.components.CameraComponent
import com.pix2d.engine.components.CircleCollider2D
import com.pix2d.engine.components.Collider2D
import com.pix2d.engine.components.ParticleSystem
import com.pix2d.engine.components.PolygonCollider2D
import com.pix2d.engine.components.RigidBody2D
import com.pix2d.engine.components.ShapeRenderer
import com.pix2d.engine.components.SpriteRenderer
import com.pix2d.engine.components.Tilemap
import com.pix2d.engine.components.Transform
import com.pix2d.engine.components.WorldText
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.ecs.World
import com.pix2d.engine.input.Input
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.Mat4
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.physics.PhysicsWorld
import com.pix2d.engine.renderer.Camera
import com.pix2d.engine.renderer.Framebuffer
import com.pix2d.engine.renderer.LineRenderer
import com.pix2d.engine.renderer.PostProcessor
import com.pix2d.engine.renderer.SpriteBatch
import com.pix2d.engine.renderer.Texture
import com.pix2d.engine.scene.Scene
import com.pix2d.engine.scene.SceneManager
import com.pix2d.engine.scripting.GameScript
import com.pix2d.engine.scripting.ScriptHolder
import com.pix2d.engine.utils.FrameBoundary
import com.pix2d.engine.utils.Logger
import com.pix2d.engine.utils.PerformanceMonitor
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/**
 * The Pix2D runtime. Owns the scene, physics, rendering, audio and the game loop.
 *
 * The engine is GL thread aware: every method that touches GL state must be called
 * from the GLSurfaceView render thread (the drawing callbacks and the editor
 * viewport callbacks run there).
 */
class Engine private constructor(val context: Context) {

    // ------------------------------------------------------------------ state

    var assets: AssetManager = AssetManager(context)
    val audio: AudioEngine = AudioEngine(context)
    val tweens: com.pix2d.engine.animation.TweenManager = com.pix2d.engine.animation.TweenManager()
    val ui: com.pix2d.engine.ui.UIManager = com.pix2d.engine.ui.UIManager()

    var scene: Scene? = null
        private set
    var physics: PhysicsWorld? = null
    var settings: ProjectSettings = ProjectSettings()

    var isPlaying: Boolean = false
        private set
    var isPaused: Boolean = false
    var isInitialized: Boolean = false
        private set
    var isEditorMode: Boolean = true
    var showGrid: Boolean = true
    var showGizmos: Boolean = true
    var showColliders: Boolean = false
    var showFpsOverlay: Boolean = true
    var showSafeArea: Boolean = false
    var useLighting: Boolean = false
    var usePostProcessing: Boolean = false

    var viewportWidth: Int = 1
    var viewportHeight: Int = 1
    var screenOrientation: Int = 0

    /** Called by the host (activity) so the engine can request redraws. */
    var requestRender: (() -> Unit)? = null
    var onFpsChanged: ((Float) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onSceneChanged: ((Scene?) -> Unit)? = null
    var onPlayStateChanged: ((Boolean) -> Unit)? = null
    /** Editor hook: draws selection outlines, gizmos and custom overlays. */
    var overlayDraw: ((LineRenderer, Camera) -> Unit)? = null
    /** Editor hook: selection id used for highlighting. */
    var selectedEntityId: Int = -1

    // ------------------------------------------------------------- renderer

    private val spriteBatch = SpriteBatch(8192)
    private val lineRenderer = LineRenderer(8192)
    private val postProcessor = PostProcessor()
    private var framebuffer: Framebuffer? = null
    val camera: Camera = Camera(1080f, 1920f)
    private val uiProjection: Mat4 = Mat4()

    private var fpsAccumulator = 0f
    private var fpsFrames = 0
    private var currentFps = 60f
    private var fixedAccumulator = 0f
    private val pendingTimers = mutableListOf<TimerEntry>()
    private val pendingActions = CopyOnWriteArrayList<() -> Unit>()
    private val loadedScripts = mutableListOf<GameScript>()
    private var editorCameraPosition: Vec2 = Vec2.ZERO
    private var editorCameraSize: Float = 6f
    private var playSnapshotJson: org.json.JSONObject? = null
    var lastError: String? = null
        private set

    private data class TimerEntry(val remaining: Float, val callback: () -> Unit)

    // =============================================================== LIFECYCLE

    fun initialize() {
        if (isInitialized) return
        isInitialized = true
        audio.init()
        assets.ensureDefaultTextures()
        Logger.i("Pix2D Engine ${BuildInfo.VERSION} ready")
    }

    fun onSurfaceCreated() {
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        if (!spriteBatch.init()) reportError("Sprite batch shader failed to compile")
        if (!lineRenderer.init()) reportError("Line shader failed to compile")
        postProcessor.init()
        assets.ensureDefaultTextures()
        Texture.white()
        Time.reset()
    }

    fun onSurfaceChanged(width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
        camera.viewportWidth = viewportWidth.toFloat()
        camera.viewportHeight = viewportHeight.toFloat()
        Input.screenWidth = viewportWidth.toFloat()
        Input.screenHeight = viewportHeight.toFloat()
        framebuffer?.delete()
        if (usePostProcessing) {
            framebuffer = Framebuffer(viewportWidth, viewportHeight).also { it.create() }
        }
        uiProjection.setOrthographic(0f, viewportWidth.toFloat(), 0f, viewportHeight.toFloat(), -1f, 1f)
    }

    fun setScene(scene: Scene?) {
        this.scene = scene
        scene?.let {
            physics = PhysicsWorld(it.world).also { world ->
                world.gravity = it.gravity
                world.onCollisionEnter { info ->
                    dispatchCollisions(info.entityA, info.entityB)
                }
                world.onTriggerEnter { info ->
                    dispatchTriggers(info.entityA, info.entityB)
                }
            }
            useLighting = it.useLighting
            if (!isPlaying) {
                editorCameraPosition = it.getMainCamera()?.transform?.position?.copyVec() ?: Vec2.ZERO
                editorCameraSize = it.getCameraComponent()?.orthographicSize ?: settings.defaultCameraSize
            }
        }
        onSceneChanged?.invoke(scene)
        requestRender?.invoke()
    }

    fun loadProject(root: java.io.File): Boolean {
        assets.setProjectRoot(root)
        settings = ProjectSettings.loadOrCreate(root)
        val startScene = assets.loadScene(settings.startScene) ?: assets.loadScene("Scenes/Main.scene")
        if (startScene != null) {
            setScene(startScene)
            SceneManager.setActive(startScene)
            return true
        }
        lastError = "No scene found in project"
        return false
    }

    // ================================================================ PLAY

    fun play() {
        val current = scene ?: return
        if (isPlaying) return
        // Snapshot scene so Stop restores the authored state exactly.
        playSnapshotJson = current.toJson()
        isPlaying = true
        isPaused = false
        Time.reset()
        Time.timeScale = 1f
        fixedAccumulator = 0f
        Input.reset()
        loadedScripts.clear()
        SceneManager.setActive(current)
        physics = PhysicsWorld(current.world).also { world ->
            world.gravity = current.gravity
            world.onCollisionEnter { info -> dispatchCollisions(info.entityA, info.entityB) }
            world.onTriggerEnter { info -> dispatchTriggers(info.entityA, info.entityB) }
        }
        worldStartScripts(current.world)
        onPlayStateChanged?.invoke(true)
        requestRender?.invoke()
    }

    fun pause() { if (!isPlaying) return; isPaused = true; Time.timeScale = 0f }
    fun resume() { if (!isPlaying) return; isPaused = false; Time.timeScale = 1f }

    fun stop() {
        if (!isPlaying) return
        isPlaying = false
        isPaused = false
        Time.timeScale = 1f
        loadedScripts.clear()
        pendingTimers.clear()
        audio.stopMusic()
        val snapshot = playSnapshotJson
        if (snapshot != null) {
            val restored = Scene.fromJson(snapshot)
            restored.filePath = scene?.filePath ?: ""
            setScene(restored)
            SceneManager.setActive(restored)
        }
        playSnapshotJson = null
        onPlayStateChanged?.invoke(false)
        requestRender?.invoke()
    }

    fun togglePlay() { if (isPlaying) stop() else play() }

    private fun worldStartScripts(world: World) {
        // Scripts may instantiate entities from onCreate/onStart, so iterate a copy.
        for (entity in world.entities.toList()) {
            for (component in entity.getAllComponents()) {
                if (component is ScriptHolder && component.enabled) {
                    component.script.entity = entity
                    component.script.onCreate()
                }
            }
        }
        for (entity in world.entities.toList()) {
            for (component in entity.getAllComponents()) {
                if (component is ScriptHolder && component.enabled) {
                    component.script.onStart()
                    component.hasStarted = true
                }
                if (component is AudioSource && component.playOnAwake && component.clipName.isNotBlank()) {
                    audio.playSfx(component.clipName, component.volume, component.pitch, component.loop)
                }
            }
        }
    }

    private fun dispatchCollisions(a: Entity, b: Entity) {
        for (component in a.getAllComponents()) {
            if (component is ScriptHolder && component.enabled) component.script.onCollisionEnter2D(b)
        }
        for (component in b.getAllComponents()) {
            if (component is ScriptHolder && component.enabled) component.script.onCollisionEnter2D(a)
        }
    }

    private fun dispatchTriggers(a: Entity, b: Entity) {
        for (component in a.getAllComponents()) {
            if (component is ScriptHolder && component.enabled) component.script.onTriggerEnter2D(b)
        }
        for (component in b.getAllComponents()) {
            if (component is ScriptHolder && component.enabled) component.script.onTriggerEnter2D(a)
        }
    }

    fun scheduleTimer(seconds: Float, callback: () -> Unit) {
        pendingTimers.add(TimerEntry(seconds.coerceAtLeast(0f), callback))
        requestRender?.invoke()
    }

    fun cancelTimers() { pendingTimers.clear() }

    fun runOnGlThread(action: () -> Unit) {
        pendingActions.add(action)
        requestRender?.invoke()
    }

    // ============================================================== FRAME

    /** Called by the GL renderer once per frame, before drawing. */
    fun update() {
        if (!isInitialized) initialize()
        if (pendingActions.isNotEmpty()) {
            val actions = pendingActions.toList()
            pendingActions.clear()
            actions.forEach { runCatching { it() }.onFailure { reportError(it.message ?: "Gl action failed") } }
        }

        val delta = if (isPlaying) Time.deltaTime else 0f
        if (isPlaying) {
            Time.tick()
            if (!isPaused) {
                runFixedUpdate()
                scene?.world?.update(delta)
                scene?.world?.lateUpdate(delta)
                updateScripts(delta)
                tweens.update(delta)
                ui.update(delta)
                updateTimers(delta)
                updateAudioSources()
            }
        } else {
            // Editor mode renders on demand: settle timing so playing a scene
            // never starts with a huge delta from the idle gap.
            Time.tick()
            Time.settle()
            ui.update(Time.unscaledDeltaTime)
        }

        // FPS
        fpsAccumulator += if (Time.unscaledDeltaTime > 0f) Time.unscaledDeltaTime else 1f / 60f
        fpsFrames++
        if (fpsAccumulator >= 0.4f) {
            currentFps = fpsFrames / fpsAccumulator
            fpsAccumulator = 0f
            fpsFrames = 0
            onFpsChanged?.invoke(currentFps)
        }
        PerformanceMonitor.endFrame()
    }

    private fun runFixedUpdate() {
        val world = scene?.world ?: return
        fixedAccumulator += Time.deltaTime
        var iterations = 0
        while (fixedAccumulator >= Time.fixedDeltaTime && iterations < 8) {
            world.fixedUpdate(Time.fixedDeltaTime)
            physics?.step(Time.fixedDeltaTime)
            fixedAccumulator -= Time.fixedDeltaTime
            iterations++
        }
    }

    private fun updateScripts(delta: Float) {
        val world = scene?.world ?: return
        for (entity in world.entities.toList()) {
            if (!entity.isActiveInHierarchy()) continue
            for (component in entity.getAllComponents()) {
                if (component is ScriptHolder && component.enabled) {
                    if (!component.hasStarted) {
                        component.script.onStart(); component.hasStarted = true
                    }
                    component.script.onUpdate(delta)
                }
            }
        }
    }

    private fun updateTimers(delta: Float) {
        if (pendingTimers.isEmpty()) return
        // Count down first, then fire. Callbacks routinely schedule new timers or
        // destroy entities, so nothing may be mutated while the list is scanned.
        val due = ArrayList<() -> Unit>(2)
        val survivors = ArrayList<TimerEntry>(pendingTimers.size)
        for (timer in pendingTimers) {
            val remaining = timer.remaining - delta
            if (remaining <= 0f) due.add(timer.callback) else survivors.add(TimerEntry(remaining, timer.callback))
        }
        pendingTimers.clear()
        pendingTimers.addAll(survivors)
        for (callback in due) runCatching { callback() }.onFailure { reportError(it.message ?: "Timer failed") }
    }

    private fun updateAudioSources() {
        val world = scene?.world ?: return
        for (entity in world.entities.toList()) {
            for (component in entity.getAllComponents()) {
                if (component is AudioSource && component.enabled && component.clipName.isNotBlank()) {
                    if (component.isPlaying && !component.playOnAwake) {
                        audio.playSfx(component.clipName, component.volume, component.pitch, component.loop)
                        component.isPlaying = false
                    }
                }
            }
        }
    }

    fun getFps(): Float = currentFps
    val currentCamera: Camera get() = camera

    /**
     * One complete frame: update, then draw. Called from the GL render thread.
     *
     * A frame must never take the whole app down: a scene that misbehaves (a user
     * script throwing, a broken component, a GL call rejected by the driver) is
     * reported through [onError] and through the crash log, the frame is skipped,
     * and the next frame is attempted normally. See [FrameBoundary] for the
     * details and the rate limiting.
     */
    fun frame() {
        val ok = frameBoundary.run(if (isPlaying) "Update" else "Render") {
            update()
            updateCount++
            render()
        }
        if (!ok) {
            // Re-arm timing so the next frame does not inherit a huge delta.
            Time.settle()
            fixedAccumulator = 0f
            pendingActions.clear()
            reportToCrashLog(frameBoundary.lastFailure)
        }
    }

    /** Failure accounting for the game loop. Hosts can read it to show an error. */
    val frameBoundary = FrameBoundary { message, error -> Logger.e(message, error) }.apply {
        onFailure = { message ->
            lastError = message
            onError?.invoke(message)
        }
    }

    /** Frames rendered since startup, including frames that were recovered from. */
    var updateCount: Long = 0L
        private set

    /** Failures seen back to back without a good frame in between. */
    val consecutiveFrameErrors: Int get() = frameBoundary.consecutiveFailures

    /** Total frames that failed since the last [resetErrorCounters]. */
    val frameErrorCount: Int get() = frameBoundary.totalFailures

    fun resetErrorCounters() {
        frameBoundary.reset()
        lastError = null
    }

    /** Records a failure to `files/logs/pix2d.log` so users can report it. */
    private fun reportToCrashLog(message: String?) {
        if (message == null) return
        runCatching {
            val dir = java.io.File(context.filesDir, "logs").apply { mkdirs() }
            val file = java.io.File(dir, "pix2d.log")
            if (file.exists() && file.length() > 512 * 1024) file.delete()
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date())
            file.appendText("$stamp  $message\n")
        }
    }

    // ============================================================= RENDER

    /** Draws the current scene. Call from the GL thread after [update]. */
    fun render(drawGrid: Boolean = showGrid) {
        if (!isInitialized) return
        val scene = this.scene
        val bg = scene?.backgroundColor ?: settings.clearColor
        GLES30.glClearColor(bg.r, bg.g, bg.b, bg.a)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        if (scene == null) return

        val mainCamera = scene.getMainCamera()
        val cameraComponent = mainCamera?.getComponent<CameraComponent>()
        val cameraTransform = mainCamera?.getComponent<Transform>()

        camera.orthographicSize = cameraComponent?.orthographicSize ?: editorCameraSize
        camera.zoom = (cameraComponent?.zoom ?: 1f).coerceAtLeast(0.01f)
        if (isPlaying || !isEditorMode) {
            val base = cameraTransform?.worldPosition ?: Vec2.ZERO
            camera.position = base + (cameraComponent?.getShakeOffset() ?: Vec2.ZERO)
        } else {
            camera.position = editorCameraPosition
            camera.orthographicSize = editorCameraSize
            camera.zoom = 1f
        }
        camera.update()

        spriteBatch.begin(camera)

        // ---- sprites, shapes, tiles, text
        for (entity in scene.getSortedRenderables()) {
            val transform = entity.getComponent<Transform>() ?: continue
            val worldPos = transform.worldPosition

            val spriteRenderer = entity.getComponent<SpriteRenderer>()
            if (spriteRenderer != null && spriteRenderer.enabled) {
                drawSpriteRenderer(spriteRenderer, transform, worldPos)
            }

            val shape = entity.getComponent<ShapeRenderer>()
            if (shape != null && shape.enabled) {
                drawShape(shape, transform, worldPos)
            }

            val tilemap = entity.getComponent<Tilemap>()
            if (tilemap != null && tilemap.enabled) {
                drawTilemap(tilemap, transform)
            }

            val text = entity.getComponent<WorldText>()
            if (text != null && text.enabled) {
                drawWorldText(text, worldPos)
            }
        }

        // ---- particles (batched after sprites for correct blending)
        for (entity in scene.world.entities) {
            val particles = entity.getComponent<ParticleSystem>() ?: continue
            if (!particles.enabled) continue
            for (p in particles.particles) {
                spriteBatch.drawQuad(p.position, Vec2(p.size, p.size), p.color, p.rotation)
            }
        }
        spriteBatch.end()

        // ---- 2D lighting pass (blend multiply over the rendered scene)
        if (useLighting && scene.useLighting) {
            renderLighting(scene)
        }

        PerformanceMonitor.drawCalls = spriteBatch.drawCallCount
        PerformanceMonitor.spriteCount = spriteBatch.spriteCount
        PerformanceMonitor.entityCount = scene.world.entityCount()
        PerformanceMonitor.textureCount = assets.textures.size

        // ---- gizmos and debug
        lineRenderer.begin(camera)
        if (drawGrid && isEditorMode) drawEditorGrid()
        if (showColliders) drawColliderDebug(scene)
        if (showGizmos && isEditorMode) drawGizmos(scene)
        if (isEditorMode) {
            val selected = if (selectedEntityId > 0) scene.world.entities.firstOrNull { it.id == selectedEntityId } else null
            if (selected != null) {
                val transform = selected.getComponent<Transform>()
                if (transform != null) {
                    val pixel = camera.worldUnitsPerPixel()
                    val size = selected.getComponent<SpriteRenderer>()?.getEffectiveSize()
                        ?: selected.getComponent<ShapeRenderer>()?.size
                        ?: selected.getComponent<BoxCollider2D>()?.size
                        ?: Vec2.ONE
                    val half = size * 0.5f
                    val center = transform.worldPosition
                    val r = transform.rotation
                    val corners = listOf(
                        center + Vec2(-half.x, -half.y).rotate(r),
                        center + Vec2(half.x, -half.y).rotate(r),
                        center + Vec2(half.x, half.y).rotate(r),
                        center + Vec2(-half.x, half.y).rotate(r)
                    )
                    lineRenderer.drawPolygon(corners, Color(1f, 0.72f, 0.2f, 0.95f))
                    for (corner in corners) lineRenderer.drawCircle(corner, pixel * 4f, Color(1f, 0.72f, 0.2f, 1f), 6)
                }
            }
        }
        overlayDraw?.invoke(lineRenderer, camera)
        lineRenderer.end()

        if (showFpsOverlay) drawFpsOverlay()
    }

    private fun drawSpriteRenderer(renderer: SpriteRenderer, transform: Transform, worldPos: Vec2) {
        val sprite = renderer.sprite
        val size = renderer.getEffectiveSize()
        val scaled = Vec2(size.x * transform.scale.x, size.y * transform.scale.y)
        val matrix = Mat4.createTRS(worldPos, transform.rotation, scaled)
        if (sprite?.texture != null) {
            spriteBatch.draw(sprite.texture, matrix, sprite.color, sprite.uvRect, sprite.flipX, sprite.flipY)
        } else if (sprite?.texturePath?.isNotBlank() == true) {
            val texture = assets.getOrCreateTexture(sprite.texturePath)
            // Cache the resolved texture so a missing/re-imported texture does not
            // re-hit the file system every frame.
            sprite.texture = texture
            spriteBatch.draw(texture, matrix, sprite.color, sprite.uvRect, sprite.flipX, sprite.flipY)
        } else {
            // Placeholder quad so authoring is never invisible.
            spriteBatch.draw(null, matrix, Color(0.55f, 0.62f, 0.72f, sprite?.color?.a ?: 1f))
        }
    }

    /**
     * 2D lighting: first multiplies the frame by the scene ambient color
     * (so unlit areas read as night), then adds radial light contributions
     * from every Light2D in the scene.
     */
    private fun renderLighting(scene: Scene) {
        val view = camera.frustum.expand(4f)
        spriteBatch.begin(camera)

        // Ambient multiply pass.
        val ambient = scene.ambientLight
        GLES30.glBlendFunc(GLES30.GL_DST_COLOR, GLES30.GL_ONE)
        spriteBatch.draw(null, Mat4.createTRS(view.center, 0f, Vec2(view.width, view.height)),
            Color(ambient.r, ambient.g, ambient.b, 1f))
        spriteBatch.end()

        // Additive light pass.
        spriteBatch.begin(camera)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
        for (entity in scene.world.entities) {
            if (!entity.isActiveInHierarchy()) continue
            val light = entity.getComponent<com.pix2d.engine.components.Light2D>() ?: continue
            if (!light.enabled) continue
            val position = entity.getComponent<Transform>()?.worldPosition ?: continue
            if (!view.contains(position)) continue
            val radius = light.radius.coerceAtLeast(0.001f)
            val intensity = light.intensity.coerceIn(0f, 4f)
            val layers = 6
            for (layer in layers downTo 1) {
                val t = layer / layers.toFloat()
                val falloff = (1f - t).let { it * it } * light.falloff.coerceIn(0.1f, 4f)
                val alpha = (intensity * falloff * 0.5f).coerceIn(0f, 1f)
                if (alpha <= 0.001f) continue
                drawFalloffDisc(position, radius * t,
                    Color(light.color.r, light.color.g, light.color.b, alpha), 24)
            }
        }
        spriteBatch.end()
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun drawFalloffDisc(center: Vec2, radius: Float, color: Color, segments: Int) {
        val thickness = radius * 0.2f
        var prev = center + Vec2(radius, 0f)
        for (i in 1..segments) {
            val angle = MathUtils.TWO_PI * i / segments
            val next = center + Vec2(kotlin.math.cos(angle) * radius, kotlin.math.sin(angle) * radius)
            spriteBatch.drawLine(prev, next, thickness, color)
            prev = next
        }
    }

    private fun drawFpsOverlay() {
        // Drawn with lines so the overlay works without a font atlas.
        val width = viewportWidth.toFloat()
        val height = viewportHeight.toFloat()
        val barWidth = 30f
        val barHeight = 8f
        val scaledWidth = (barWidth * currentFps / 60f).coerceAtMost(barWidth)
        val x = width - barWidth - 12f
        val y = height - barHeight - 12f
        val matrix = Mat4().setOrthographic(0f, width, 0f, height, -1f, 1f)

        val batch = spriteBatch
        batch.begin(matrix, Mat4())
        val fpsColor = when {
            currentFps >= 55f -> Color(0.35f, 0.9f, 0.45f, 1f)
            currentFps >= 30f -> Color(1f, 0.85f, 0.3f, 1f)
            else -> Color(1f, 0.35f, 0.35f, 1f)
        }
        batch.drawQuad(Vec2(x + barWidth * 0.5f, y + barHeight * 0.5f), Vec2(barWidth, barHeight), Color(0f, 0f, 0f, 0.6f))
        batch.drawQuad(Vec2(x + scaledWidth * 0.5f, y + barHeight * 0.5f), Vec2(scaledWidth, barHeight), fpsColor)
        batch.end()
    }

    private fun drawShape(shape: ShapeRenderer, transform: Transform, worldPos: Vec2) {
        val rotation = transform.rotation
        when (shape.shape) {
            ShapeRenderer.Shape.RECT -> {
                val size = Vec2(shape.size.x * abs(transform.scale.x), shape.size.y * abs(transform.scale.y))
                if (shape.outline) {
                    val half = size * 0.5f
                    val a = worldPos + Vec2(-half.x, -half.y).rotate(rotation)
                    val b = worldPos + Vec2(half.x, -half.y).rotate(rotation)
                    val c = worldPos + Vec2(half.x, half.y).rotate(rotation)
                    val d = worldPos + Vec2(-half.x, half.y).rotate(rotation)
                    val thickness = shape.outlineWidth.coerceAtLeast(0.02f)
                    spriteBatch.drawLine(a, b, thickness, shape.color)
                    spriteBatch.drawLine(b, c, thickness, shape.color)
                    spriteBatch.drawLine(c, d, thickness, shape.color)
                    spriteBatch.drawLine(d, a, thickness, shape.color)
                } else {
                    spriteBatch.draw(null, Mat4.createTRS(worldPos, rotation, size), shape.color)
                }
            }
            ShapeRenderer.Shape.CIRCLE -> {
                val radius = shape.size.x * 0.5f * abs(transform.scale.x)
                if (shape.outline) {
                    val segments = shape.segments.coerceIn(8, 64)
                    var prev = worldPos + Vec2(radius, 0f)
                    for (i in 1..segments) {
                        val angle = MathUtils.TWO_PI * i / segments
                        val next = worldPos + Vec2(kotlin.math.cos(angle) * radius, kotlin.math.sin(angle) * radius)
                        spriteBatch.drawLine(prev, next, shape.outlineWidth.coerceAtLeast(0.02f), shape.color)
                        prev = next
                    }
                } else {
                    drawFilledCircle(worldPos, radius, shape.color, shape.segments.coerceIn(8, 48))
                }
            }
            ShapeRenderer.Shape.TRIANGLE -> {
                val r = shape.size.x * 0.5f * abs(transform.scale.x)
                val p1 = worldPos + Vec2(0f, r).rotate(rotation)
                val p2 = worldPos + Vec2(-r, -r).rotate(rotation)
                val p3 = worldPos + Vec2(r, -r).rotate(rotation)
                val thickness = shape.outlineWidth.coerceAtLeast(0.02f)
                spriteBatch.drawLine(p1, p2, thickness, shape.color)
                spriteBatch.drawLine(p2, p3, thickness, shape.color)
                spriteBatch.drawLine(p3, p1, thickness, shape.color)
            }
            ShapeRenderer.Shape.LINE -> {
                val half = shape.size.x * 0.5f * abs(transform.scale.x)
                val a = worldPos + Vec2(-half, 0f).rotate(rotation)
                val b = worldPos + Vec2(half, 0f).rotate(rotation)
                spriteBatch.drawLine(a, b, shape.outlineWidth.coerceAtLeast(0.02f), shape.color)
            }
        }
    }

    private fun drawFilledCircle(center: Vec2, radius: Float, color: Color, segments: Int) {
        val step = MathUtils.TWO_PI / segments
        var prev = center + Vec2(radius, 0f)
        for (i in 1..segments) {
            val angle = step * i
            val next = center + Vec2(kotlin.math.cos(angle) * radius, kotlin.math.sin(angle) * radius)
            spriteBatch.drawLine(prev, next, radius * 0.35f, color)
            prev = next
        }
    }

    private fun drawTilemap(tilemap: Tilemap, transform: Transform) {
        if (tilemap.tiles.isEmpty()) return
        val texture = if (tilemap.tilesetName.isNotBlank()) assets.getOrCreateTexture(tilemap.tilesetName) else null
        val origin = transform.worldPosition
        val tileSize = Vec2(tilemap.tileSize.x * abs(transform.scale.x), tilemap.tileSize.y * abs(transform.scale.y))
        for ((key, id) in tilemap.tiles) {
            val x = (key shr 32).toInt()
            val y = (key and 0xFFFFFFFFL).toInt()
            // Skip tiles outside the camera to keep draw count low.
            val position = origin + Vec2(x * tileSize.x, y * tileSize.y) + tileSize * 0.5f
            if (!camera.isPointVisible(position)) continue
            val matrix = Mat4.createTRS(position, transform.rotation, tileSize)
            if (texture != null) {
                spriteBatch.draw(texture, matrix, Color.WHITE, tilemap.getUv(id))
            } else {
                val shade = 0.35f + ((id * 37) % 60) / 100f
                spriteBatch.draw(null, matrix, Color(shade, shade * 0.8f, shade * 0.6f, 1f))
            }
        }
    }

    /** Text is rendered as a simple 5x7 bitmap font in world units. */
    private fun drawWorldText(text: WorldText, position: Vec2) {
        val charWidth = text.fontSize / text.pixelsPerUnit * 0.6f
        val charHeight = text.fontSize / text.pixelsPerUnit
        val totalWidth = text.text.length * charWidth
        val startX = when (text.alignment) {
            WorldText.TextAlign.CENTER -> position.x - totalWidth * 0.5f
            WorldText.TextAlign.RIGHT -> position.x - totalWidth
            else -> position.x
        }
        for ((index, char) in text.text.withIndex()) {
            if (char == ' ') continue
            val x = startX + index * charWidth
            val glyphSize = Vec2(charWidth * 0.8f, charHeight)
            spriteBatch.drawQuad(Vec2(x + charWidth * 0.5f, position.y), glyphSize, text.color)
        }
    }

    private fun drawEditorGrid() {
        val spacing = when {
            camera.orthographicSize < 3f -> 0.5f
            camera.orthographicSize < 8f -> 1f
            camera.orthographicSize < 20f -> 2f
            else -> 5f
        }
        val view = camera.frustum.expand(spacing * 3f)
        val minor = Color(1f, 1f, 1f, 0.05f)
        val major = Color(1f, 1f, 1f, 0.12f)
        val axisX = Color(0.9f, 0.3f, 0.35f, 0.5f)
        val axisY = Color(0.35f, 0.9f, 0.45f, 0.5f)

        var x = kotlin.math.floor(view.left / spacing) * spacing
        while (x <= view.right) {
            val color = if (abs(x) < 0.001f) axisY else if (abs(x % (spacing * 5f)) < 0.001f) major else minor
            lineRenderer.drawLine(Vec2(x, view.bottom), Vec2(x, view.top), color)
            x += spacing
        }
        var y = kotlin.math.floor(view.bottom / spacing) * spacing
        while (y <= view.top) {
            val color = if (abs(y) < 0.001f) axisX else if (abs(y % (spacing * 5f)) < 0.001f) major else minor
            lineRenderer.drawLine(Vec2(view.left, y), Vec2(view.right, y), color)
            y += spacing
        }
    }

    private fun drawColliderDebug(scene: Scene) {
        for (entity in scene.world.entities) {
            if (!entity.isActiveInHierarchy()) continue
            val transform = entity.getComponent<Transform>() ?: continue
            val collider = entity.getComponent<BoxCollider2D>()
                ?: entity.getComponent<CircleCollider2D>()
                ?: entity.getComponent<PolygonCollider2D>()
                ?: continue
            if (!collider.enabled) continue
            val color = if (collider.isTrigger) Color(0.3f, 0.9f, 1f, 0.9f) else Color(0.35f, 1f, 0.5f, 0.9f)
            when (collider) {
                is BoxCollider2D -> lineRenderer.drawRect(collider.getBounds(transform), color)
                is CircleCollider2D -> lineRenderer.drawCircle(collider.getCenter(transform),
                    collider.radius * abs(transform.scale.x), color, 24)
                is PolygonCollider2D -> lineRenderer.drawPolygon(collider.getWorldPoints(transform), color)
                else -> {}
            }
        }
    }

    private fun drawGizmos(scene: Scene) {
        for (entity in scene.world.entities) {
            if (!entity.isActiveInHierarchy()) continue
            val transform = entity.getComponent<Transform>() ?: continue
            val position = transform.worldPosition
            val axisLength = 0.4f / camera.zoom
            lineRenderer.drawLine(position, position + Vec2(axisLength, 0f).rotate(transform.rotation), Color(0.95f, 0.35f, 0.35f, 0.9f))
            lineRenderer.drawLine(position, position + Vec2(0f, axisLength).rotate(transform.rotation), Color(0.35f, 0.95f, 0.45f, 0.9f))
        }
    }

    /** UI projection for screen-space drawing helper functions. */
    fun uiProjectionMatrix(): Mat4 = uiProjection

    fun getRenderStats(): String =
        "FPS ${currentFps.toInt()}  draw calls ${PerformanceMonitor.drawCalls}  entities ${scene?.world?.entityCount() ?: 0}"

    // ============================================================ COORDS

    fun screenToWorld(screen: Vec2): Vec2 = camera.screenToWorld(screen)
    fun worldToScreen(world: Vec2): Vec2 = camera.worldToScreen(world)
    fun worldUnitsPerPixel(): Float = camera.worldUnitsPerPixel()

    fun screenToEditorWorld(screen: Vec2): Vec2 {
        val savedPosition = camera.position
        val savedSize = camera.orthographicSize
        val savedZoom = camera.zoom
        camera.position = editorCameraPosition
        camera.orthographicSize = editorCameraSize
        camera.zoom = 1f
        camera.update()
        val result = camera.screenToWorld(screen)
        camera.position = savedPosition
        camera.orthographicSize = savedSize
        camera.zoom = savedZoom
        camera.update()
        return result
    }

    fun panEditorCamera(deltaPixels: Vec2) {
        val unitsPerPixel = (editorCameraSize * 2f) / viewportHeight.coerceAtLeast(1)
        editorCameraPosition -= Vec2(deltaPixels.x * unitsPerPixel, -deltaPixels.y * unitsPerPixel)
        requestRender?.invoke()
    }

    fun zoomEditorCamera(factor: Float, focusScreen: Vec2 = Vec2(viewportWidth / 2f, viewportHeight / 2f)) {
        val before = screenToEditorWorld(focusScreen)
        editorCameraSize = (editorCameraSize / factor).coerceIn(0.25f, 200f)
        val after = screenToEditorWorld(focusScreen)
        editorCameraPosition += before - after
        requestRender?.invoke()
    }

    fun setEditorCamera(position: Vec2, size: Float) {
        editorCameraPosition = position.copyVec()
        editorCameraSize = size.coerceIn(0.25f, 200f)
        requestRender?.invoke()
    }
    fun getEditorCameraPosition(): Vec2 = editorCameraPosition.copyVec()
    fun getEditorCameraSize(): Float = editorCameraSize
    fun focusEditorOn(worldPosition: Vec2) { editorCameraPosition = worldPosition.copyVec(); requestRender?.invoke() }
    fun frameAll() { editorCameraPosition = Vec2.ZERO; editorCameraSize = 8f; requestRender?.invoke() }

    /** Hit test entity under a world point (topmost first). */
    fun pickEntity(worldPoint: Vec2, scene: Scene? = this.scene): Entity? {
        val scene = scene ?: return null
        val candidates = scene.getSortedRenderables().reversed()
        for (entity in candidates) {
            val transform = entity.getComponent<Transform>() ?: continue
            val position = transform.worldPosition
            val size = entity.getComponent<SpriteRenderer>()?.getEffectiveSize()
                ?: entity.getComponent<ShapeRenderer>()?.size
                ?: Vec2(0.6f, 0.6f)
            val rect = Rect.fromCenter(position, Vec2(size.x * abs(transform.scale.x), size.y * abs(transform.scale.y)))
            if (rect.contains(worldPoint)) return entity
        }
        return null
    }

    fun pickEntitiesInRect(worldRect: Rect, scene: Scene? = this.scene): List<Entity> {
        val scene = scene ?: return emptyList()
        return scene.getSortedRenderables().filter { entity ->
            val transform = entity.getComponent<Transform>() ?: return@filter false
            val size = entity.getComponent<SpriteRenderer>()?.getEffectiveSize()
                ?: entity.getComponent<ShapeRenderer>()?.size ?: Vec2(0.6f, 0.6f)
            Rect.fromCenter(transform.worldPosition,
                Vec2(size.x * abs(transform.scale.x), size.y * abs(transform.scale.y))).intersects(worldRect)
        }
    }

    // ============================================================ DISPOSE

    fun dispose() {
        spriteBatch.dispose()
        lineRenderer.dispose()
        postProcessor.dispose()
        framebuffer?.delete()
        audio.dispose()
        assets.dispose()
        Texture.releaseShared()
        isInitialized = false
    }

    private fun reportError(message: String) {
        lastError = message
        Logger.e(message)
        onError?.invoke(message)
    }

    fun requireScene(): Scene? = scene

    companion object {
        @Volatile
        private var instance: Engine? = null

        fun get(context: Context): Engine {
            return instance ?: synchronized(this) {
                instance ?: Engine(context.applicationContext).also { instance = it }
            }
        }

        val engine: Engine?
            get() = instance

        val scene: Scene? get() = instance?.scene
        val world: World? get() = instance?.scene?.world
        val audio: AudioEngine? get() = instance?.audio
        val tweens: com.pix2d.engine.animation.TweenManager? get() = instance?.tweens
        val assets: AssetManager? get() = instance?.assets
        val physics: PhysicsWorld? get() = instance?.physics
        val isPlaying: Boolean get() = instance?.isPlaying == true

        fun screenToWorld(screen: Vec2): Vec2 = instance?.screenToWorld(screen) ?: screen
        fun worldToScreen(world: Vec2): Vec2 = instance?.worldToScreen(world) ?: world
        fun scheduleTimer(seconds: Float, callback: () -> Unit) { instance?.scheduleTimer(seconds, callback) }
        fun requestRender() { instance?.requestRender?.invoke() }
        fun destroy() { instance?.dispose(); instance = null }
    }
}

/**
 * Names shared between the engine, the Maker and the runtime shell so the
 * library modules never need to depend on the application module.
 */
object RuntimeContract {
    const val PLAYER_ACTIVITY = "com.pix2d.app.PlayerActivity"
    const val EDITOR_ACTIVITY = "com.pix2d.editor.EditorActivity"
    const val EXTRA_PROJECT_PATH = "pix2d.player.project"
    const val EXTRA_SCENE_PATH = "scenePath"
}

object BuildInfo {
    const val VERSION = "1.0.0"
    const val CODENAME = "Nova"
}

/** Optional helper surface used by activities that host the engine in a GLSurfaceView. */
abstract class EngineRenderer(val engine: Engine) : GLSurfaceView.Renderer {
    override fun onSurfaceCreated(gl: javax.microedition.khronos.opengles.GL10?, config: javax.microedition.khronos.egl.EGLConfig?) {
        engine.initialize()
        engine.onSurfaceCreated()
    }
    override fun onSurfaceChanged(gl: javax.microedition.khronos.opengles.GL10?, width: Int, height: Int) {
        engine.onSurfaceChanged(width, height)
    }
    override fun onDrawFrame(gl: javax.microedition.khronos.opengles.GL10?) {
        engine.update()
        engine.render()
    }
}
