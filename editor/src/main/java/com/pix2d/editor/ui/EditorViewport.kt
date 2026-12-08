package com.pix2d.editor.ui

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import com.pix2d.engine.core.Engine
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import com.pix2d.editor.gizmo.Gizmo
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

/**
 * The Maker's scene view: a GLSurfaceView that renders the editor camera,
 * handles orbit/pan/zoom, entity picking, marquee selection and gizmo drags.
 */
@SuppressLint("ViewConstructor")
class EditorViewport(context: Context, private val engine: Engine) : GLSurfaceView(context) {

    var gizmo: Gizmo? = null
    var onSelectionChanged: ((Int) -> Unit)? = null
    var onEntitiesSelected: ((List<Int>) -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null
    var onSelectionCleared: (() -> Unit)? = null
    var onDragCommitted: ((Int) -> Unit)? = null
    var onDoubleTap: ((Vec2) -> Unit)? = null

    var interactionMode: InteractionMode = InteractionMode.SELECT
        set(value) { field = value; onStatus?.invoke(value.label) }
    var enableGizmo: Boolean = true
    var isPlayingView: Boolean = false

    enum class InteractionMode(val label: String) {
        SELECT("Select"), PAN("Pan"), MOVE("Move"), ROTATE("Rotate"), SCALE("Scale"), PAINT("Paint")
    }

    private var lastTouch: Vec2 = Vec2.ZERO
    private var isPanning = false
    private var isDraggingGizmo = false
    private var activePointerId = -1
    private var downPoint: Vec2 = Vec2.ZERO
    private var downTime: Long = 0
    private var isMarquee = false
    private var marqueeStart: Vec2 = Vec2.ZERO
    private var marqueeEnd: Vec2 = Vec2.ZERO
    private var lastTapTime: Long = 0
    private var lastTapPoint: Vec2 = Vec2.ZERO
    private var lastDistance = 0f

    var onMarquee: ((Rect) -> Unit)? = null
    var onPaintAt: ((Vec2) -> Unit)? = null

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        isFocusable = true
        isFocusableInTouchMode = true
        renderMode = RENDERMODE_WHEN_DIRTY
        engine.requestRender = { requestRender() }
        engine.overlayDraw = { lines, camera ->
            if (enableGizmo && !isPlayingView) {
                val scene = engine.scene
                val selected = scene?.world?.entities?.firstOrNull { it.id == engine.selectedEntityId }
                gizmo?.draw(lines, camera, selected)
                if (isMarquee) {
                    lines.drawRect(
                        Rect(
                            minOf(marqueeStart.x, marqueeEnd.x), minOf(marqueeStart.y, marqueeEnd.y),
                            abs(marqueeEnd.x - marqueeStart.x), abs(marqueeEnd.y - marqueeStart.y)
                        ),
                        com.pix2d.engine.math.Color(0.25f, 0.55f, 1f, 0.9f)
                    )
                }
            }
        }
        setRenderer(object : Renderer {
            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                engine.initialize()
                engine.onSurfaceCreated()
            }
            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                engine.onSurfaceChanged(width, height)
            }
            override fun onDrawFrame(gl: GL10?) {
                engine.update()
                engine.render()
            }
        })
        post { requestRender() }
    }

    fun refresh() {
        engine.setEditorCamera(engine.getEditorCameraPosition(), engine.getEditorCameraSize())
        requestRender()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val screenPoint = Vec2(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                downPoint = screenPoint
                lastTouch = screenPoint
                downTime = System.currentTimeMillis()
                isPanning = false
                isMarquee = false

                val selected = engine.scene?.world?.entities?.firstOrNull { it.id == engine.selectedEntityId }
                val startedGizmo = enableGizmo && !isPlayingView && gizmo != null &&
                    interactionMode != InteractionMode.PAN &&
                    gizmo!!.onPointerDown(screenPoint, engine.camera, selected)
                isDraggingGizmo = startedGizmo
                if (startedGizmo) {
                    onStatus?.invoke(gizmo!!.statusText(selected!!))
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    handlePinch(event)
                    return true
                }
                val point = Vec2(event.x, event.y)
                val delta = point - lastTouch
                lastTouch = point

                if (isDraggingGizmo) {
                    val selected = engine.scene?.world?.entities?.firstOrNull { it.id == engine.selectedEntityId }
                    gizmo?.onPointerMove(point, engine.camera, selected)
                    requestRender()
                    return true
                }

                if (interactionMode == InteractionMode.PAN) {
                    engine.panEditorCamera(delta)
                    isPanning = true
                    requestRender()
                    return true
                }

                if (interactionMode == InteractionMode.PAINT) {
                    onPaintAt?.invoke(engine.screenToEditorWorld(point))
                    requestRender()
                    return true
                }

                if (!isMarquee && point.distance(downPoint) > Theme.dpF(context, 6f)) {
                    isMarquee = true
                    marqueeStart = downPoint
                }
                if (isMarquee) {
                    marqueeEnd = point
                    val rect = Rect(
                        minOf(marqueeStart.x, marqueeEnd.x), minOf(marqueeStart.y, marqueeEnd.y),
                        abs(marqueeEnd.x - marqueeStart.x), abs(marqueeEnd.y - marqueeStart.y)
                    )
                    onMarquee?.invoke(rect)
                    requestRender()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    lastDistance = pointerDistance(event)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val point = Vec2(event.x, event.y)
                if (isDraggingGizmo) {
                    gizmo?.onPointerUp()
                    isDraggingGizmo = false
                    onDragCommitted?.invoke(engine.selectedEntityId)
                    requestRender()
                    return true
                }
                if (isMarquee) {
                    isMarquee = false
                    val rect = Rect(
                        minOf(marqueeStart.x, marqueeEnd.x), minOf(marqueeStart.y, marqueeEnd.y),
                        abs(marqueeEnd.x - marqueeStart.x), abs(marqueeEnd.y - marqueeStart.y)
                    )
                    if (rect.width > 8f && rect.height > 8f) selectInRect(rect)
                    else performTap(point)
                    requestRender()
                    return true
                }
                if (System.currentTimeMillis() - downTime < 400 && point.distance(downPoint) < 20f) performTap(point)
                requestRender()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handlePinch(event: MotionEvent) {
        if (event.pointerCount < 2) return
        val distance = pointerDistance(event)
        if (lastDistance > 0f) {
            val factor = distance / lastDistance
            if (abs(factor - 1f) > 0.001f) {
                val focus = Vec2((event.getX(0) + event.getX(1)) * 0.5f, (event.getY(0) + event.getY(1)) * 0.5f)
                engine.zoomEditorCamera(factor, focus)
                requestRender()
            }
        }
        lastDistance = distance
    }

    private fun pointerDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    private fun performTap(screenPoint: Vec2) {
        if (isPlayingView) return
        val now = System.currentTimeMillis()
        val world = engine.screenToEditorWorld(screenPoint)

        // Double tap focuses the camera on the point
        if (now - lastTapTime < 320 && screenPoint.distance(lastTapPoint) < 40f) {
            onDoubleTap?.invoke(world)
            lastTapTime = 0
            return
        }
        lastTapTime = now
        lastTapPoint = screenPoint

        val entity = engine.pickEntity(world)
        if (entity == null) {
            onSelectionCleared?.invoke()
            engine.selectedEntityId = -1
            onSelectionChanged?.invoke(-1)
        } else {
            engine.selectedEntityId = entity.id
            onSelectionChanged?.invoke(entity.id)
        }
        requestRender()
    }

    private fun selectInRect(screenRect: Rect) {
        val worldA = engine.screenToEditorWorld(Vec2(screenRect.left, screenRect.top))
        val worldB = engine.screenToEditorWorld(Vec2(screenRect.right, screenRect.bottom))
        val worldRect = Rect(
            minOf(worldA.x, worldB.x), minOf(worldA.y, worldB.y),
            abs(worldB.x - worldA.x), abs(worldB.y - worldA.y)
        )
        val entities = engine.pickEntitiesInRect(worldRect)
        onEntitiesSelected?.invoke(entities.map { it.id })
        if (entities.isNotEmpty()) {
            engine.selectedEntityId = entities.first().id
            onSelectionChanged?.invoke(entities.first().id)
        }
        requestRender()
    }

    fun zoomBy(factor: Float) {
        engine.zoomEditorCamera(factor)
        requestRender()
    }

    fun frameSelection() {
        val scene = engine.scene ?: return
        val selected = scene.world.entities.firstOrNull { it.id == engine.selectedEntityId }
        if (selected != null) {
            engine.focusEditorOn(selected.transform.worldPosition)
        } else {
            engine.frameAll()
        }
        requestRender()
    }
}
