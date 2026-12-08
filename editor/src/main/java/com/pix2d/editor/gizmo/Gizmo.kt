package com.pix2d.editor.gizmo

import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.input.Input
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2
import com.pix2d.engine.renderer.Camera
import com.pix2d.engine.renderer.LineRenderer
import kotlin.math.abs

/** What the current gizmo drag is doing. */
enum class GizmoMode { TRANSLATE, ROTATE, SCALE, RECT }

/**
 * On-screen manipulation handles for the selected entity.
 *
 * Handles are drawn with the line renderer in world space but sized in pixels,
 * so they stay a constant size on screen at any zoom (like Unity).
 */
class Gizmo {

    var mode: GizmoMode = GizmoMode.TRANSLATE
    var snapEnabled: Boolean = false
    var snapStep: Float = 0.25f
    var axisLock: Axis = Axis.NONE
    var handleSizePx: Float = 26f
    var showBounds: Boolean = true

    enum class Axis { NONE, X, Y, BOTH }
    enum class Handle { NONE, CENTER, X_AXIS, Y_AXIS, ROTATE, SCALE_TOP, SCALE_BOTTOM, SCALE_LEFT, SCALE_RIGHT, SCALE_CORNER }

    var activeHandle: Handle = Handle.NONE
        private set
    var isDragging: Boolean = false
        private set

    private var dragStartWorld: Vec2 = Vec2.ZERO
    private var dragStartEntityPosition: Vec2 = Vec2.ZERO
    private var dragStartRotation: Float = 0f
    private var dragStartScale: Vec2 = Vec2.ONE
    private var dragStartAngle: Float = 0f

    var onDragStart: (() -> Unit)? = null
    var onDrag: (() -> Unit)? = null
    var onDragEnd: (() -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null

    /** Distance in world units that equals one pixel on screen. */
    private fun pixelSize(camera: Camera): Float = camera.worldUnitsPerPixel()

    /** Returns true when the pointer landed on a handle (drag started). */
    fun onPointerDown(screenPoint: Vec2, camera: Camera, entity: Entity?): Boolean {
        if (entity == null) return false
        val transform = entity.getComponent<com.pix2d.engine.components.Transform>() ?: return false
        val world = camera.screenToWorld(screenPoint)
        val center = transform.worldPosition
        val pixel = pixelSize(camera)
        val handleWorld = handleSizePx * pixel

        activeHandle = hitTest(world, center, transform.rotation, handleWorld)
        if (activeHandle == Handle.NONE) return false

        isDragging = true
        dragStartWorld = world
        dragStartEntityPosition = transform.position.copyVec()
        dragStartRotation = transform.rotation
        dragStartScale = transform.scale.copyVec()
        dragStartAngle = (world - center).angleDegrees()
        onDragStart?.invoke()
        onStatus?.invoke(statusText(entity))
        return true
    }

    fun onPointerMove(screenPoint: Vec2, camera: Camera, entity: Entity?) {
        if (!isDragging || entity == null) return
        val transform = entity.getComponent<com.pix2d.engine.components.Transform>() ?: return
        val world = camera.screenToWorld(screenPoint)
        val delta = world - dragStartWorld

        when (mode) {
            GizmoMode.TRANSLATE -> {
                var move = delta
                when (activeHandle) {
                    Handle.X_AXIS -> move = Vec2(delta.x, 0f)
                    Handle.Y_AXIS -> move = Vec2(0f, delta.y)
                    else -> {}
                }
                if (snapEnabled) {
                    val target = dragStartEntityPosition + move
                    transform.position = Vec2(MathUtils.snap(target.x, snapStep), MathUtils.snap(target.y, snapStep))
                } else {
                    transform.position = dragStartEntityPosition + move
                }
            }
            GizmoMode.ROTATE -> {
                val currentAngle = (world - transform.worldPosition).angleDegrees()
                var rotation = dragStartRotation + (currentAngle - dragStartAngle)
                if (snapEnabled) rotation = MathUtils.snap(rotation, 15f)
                transform.rotation = rotation
            }
            GizmoMode.SCALE -> {
                val extent = handleWorldSafe(camera)
                var scale = Vec2(
                    (dragStartScale.x * (1f + delta.x * 0.5f / extent)).coerceAtLeast(0.01f),
                    (dragStartScale.y * (1f + delta.y * 0.5f / extent)).coerceAtLeast(0.01f)
                )
                if (snapEnabled) {
                    scale = Vec2(
                        MathUtils.snap(scale.x, 0.1f).coerceAtLeast(0.01f),
                        MathUtils.snap(scale.y, 0.1f).coerceAtLeast(0.01f)
                    )
                }
                transform.scale = scale
                onStatus?.invoke("Scale ${"%.2f".format(scale.x)} x ${"%.2f".format(scale.y)}")
            }
            GizmoMode.RECT -> {
                val renderer = entity.getComponent<com.pix2d.engine.components.ShapeRenderer>()
                if (renderer != null) {
                    val newSize = Vec2(
                        (renderer.size.x + delta.x * 2f).coerceAtLeast(0.05f),
                        (renderer.size.y + delta.y * 2f).coerceAtLeast(0.05f)
                    )
                    renderer.size = newSize
                }
            }
        }
        onDrag?.invoke()
    }

    fun onPointerUp() {
        if (!isDragging) return
        isDragging = false
        activeHandle = Handle.NONE
        onDragEnd?.invoke()
    }

    fun cancel() { isDragging = false; activeHandle = Handle.NONE }

    private fun handleWorldSafe(camera: Camera): Float = (handleSizePx * pixelSize(camera)).coerceAtLeast(0.0001f)

    private fun hitTest(world: Vec2, center: Vec2, rotation: Float, handleWorld: Float): Handle {
        when (mode) {
            GizmoMode.TRANSLATE -> {
                if (world.distance(center) <= handleWorld * 0.55f) return Handle.CENTER
                val xEnd = center + Vec2(handleWorld * 1.6f, 0f).rotate(rotation)
                val yEnd = center + Vec2(0f, handleWorld * 1.6f).rotate(rotation)
                if (MathUtils.distanceToLineSegment(world, center, xEnd) <= handleWorld * 0.32f) return Handle.X_AXIS
                if (MathUtils.distanceToLineSegment(world, center, yEnd) <= handleWorld * 0.32f) return Handle.Y_AXIS
            }
            GizmoMode.ROTATE -> {
                val distance = world.distance(center)
                if (abs(distance - handleWorld * 1.45f) <= handleWorld * 0.35f) return Handle.ROTATE
            }
            GizmoMode.SCALE -> {
                val corners = listOf(
                    center + Vec2(handleWorld, handleWorld).rotate(rotation) to Handle.SCALE_CORNER,
                    center + Vec2(handleWorld, 0f).rotate(rotation) to Handle.SCALE_RIGHT,
                    center + Vec2(-handleWorld, 0f).rotate(rotation) to Handle.SCALE_LEFT,
                    center + Vec2(0f, handleWorld).rotate(rotation) to Handle.SCALE_TOP,
                    center + Vec2(0f, -handleWorld).rotate(rotation) to Handle.SCALE_BOTTOM
                )
                for ((point, handle) in corners) {
                    if (world.distance(point) <= handleWorld * 0.4f) return handle
                }
            }
            GizmoMode.RECT -> {
                if (world.distance(center) <= handleWorld * 0.6f) return Handle.CENTER
            }
        }
        return Handle.NONE
    }

    /** Draws the gizmo for the selected entity. */
    fun draw(lines: LineRenderer, camera: Camera, entity: Entity?) {
        if (entity == null) return
        val transform = entity.getComponent<com.pix2d.engine.components.Transform>() ?: return
        val center = transform.worldPosition
        val pixel = pixelSize(camera)
        val handleWorld = handleSizePx * pixel
        val rotation = transform.rotation

        val xColor = if (activeHandle == Handle.X_AXIS) Color(1f, 0.85f, 0.3f, 1f) else Color(0.95f, 0.32f, 0.36f, 1f)
        val yColor = if (activeHandle == Handle.Y_AXIS) Color(1f, 0.85f, 0.3f, 1f) else Color(0.35f, 0.9f, 0.45f, 1f)
        val centerColor = if (activeHandle == Handle.CENTER) Color(1f, 0.85f, 0.3f, 1f) else Color(0.95f, 0.95f, 1f, 1f)

        if (showBounds) {
            val size = boundsSize(entity)
            val half = size * 0.5f
            val corners = listOf(
                center + Vec2(-half.x, -half.y).rotate(rotation),
                center + Vec2(half.x, -half.y).rotate(rotation),
                center + Vec2(half.x, half.y).rotate(rotation),
                center + Vec2(-half.x, half.y).rotate(rotation)
            )
            lines.drawPolygon(corners, Color(0.35f, 0.65f, 1f, 0.55f))
        }

        when (mode) {
            GizmoMode.TRANSLATE -> {
                val xEnd = center + Vec2(handleWorld * 1.6f, 0f).rotate(rotation)
                val yEnd = center + Vec2(0f, handleWorld * 1.6f).rotate(rotation)
                lines.drawLine(center, xEnd, xColor)
                lines.drawLine(center, yEnd, yColor)
                lines.drawArrow(center, xEnd, xColor)
                lines.drawArrow(center, yEnd, yColor)
                lines.drawCircle(xEnd, handleWorld * 0.16f, xColor, 10)
                lines.drawCircle(yEnd, handleWorld * 0.16f, yColor, 10)
                lines.drawCircle(center, handleWorld * 0.45f, centerColor, 16)
            }
            GizmoMode.ROTATE -> {
                val radius = handleWorld * 1.45f
                lines.drawCircle(center, radius, Color(0.4f, 0.75f, 1f, 0.9f), 40)
                val angle = if (isDragging) dragStartAngle else 0f
                val handle = center + Vec2(radius, 0f).rotate(angle)
                lines.drawCircle(handle, handleWorld * 0.18f, Color(1f, 0.85f, 0.3f, 1f), 12)
            }
            GizmoMode.SCALE -> {
                val corners = listOf(
                    center + Vec2(handleWorld, handleWorld).rotate(rotation),
                    center + Vec2(-handleWorld, handleWorld).rotate(rotation),
                    center + Vec2(-handleWorld, -handleWorld).rotate(rotation),
                    center + Vec2(handleWorld, -handleWorld).rotate(rotation)
                )
                lines.drawPolygon(corners, Color(0.45f, 0.85f, 1f, 0.7f))
                for (corner in corners) lines.drawCircle(corner, handleWorld * 0.12f, Color(1f, 1f, 1f, 0.9f), 8)
                lines.drawLine(center + Vec2(handleWorld, 0f).rotate(rotation), center + Vec2(handleWorld * 1.4f, 0f).rotate(rotation), xColor)
                lines.drawLine(center + Vec2(0f, handleWorld).rotate(rotation), center + Vec2(0f, handleWorld * 1.4f).rotate(rotation), yColor)
            }
            GizmoMode.RECT -> {
                val size = boundsSize(entity)
                val half = size * 0.5f
                val corners = listOf(
                    center + Vec2(-half.x, -half.y).rotate(rotation),
                    center + Vec2(half.x, -half.y).rotate(rotation),
                    center + Vec2(half.x, half.y).rotate(rotation),
                    center + Vec2(-half.x, half.y).rotate(rotation)
                )
                for (corner in corners) {
                    lines.drawRect(Rect.fromCenter(corner, Vec2(handleWorld * 0.22f, handleWorld * 0.22f)),
                        Color(1f, 0.85f, 0.3f, 1f))
                }
            }
        }
    }

    fun boundsSize(entity: Entity): Vec2 {
        entity.getComponent<com.pix2d.engine.components.SpriteRenderer>()?.let { return it.getEffectiveSize() }
        entity.getComponent<com.pix2d.engine.components.ShapeRenderer>()?.let { return it.size }
        entity.getComponent<com.pix2d.engine.components.BoxCollider2D>()?.let { return it.size }
        val circle = entity.getComponent<com.pix2d.engine.components.CircleCollider2D>()
        if (circle != null) return Vec2(circle.radius * 2f, circle.radius * 2f)
        return Vec2(1f, 1f)
    }

    fun statusText(entity: Entity): String {
        val transform = entity.getComponent<com.pix2d.engine.components.Transform>() ?: return ""
        return when (mode) {
            GizmoMode.TRANSLATE -> "Move  X ${"%.2f".format(transform.position.x)}  Y ${"%.2f".format(transform.position.y)}"
            GizmoMode.ROTATE -> "Rotate ${"%.1f".format(transform.rotation)}°"
            GizmoMode.SCALE -> "Scale ${"%.2f".format(transform.scale.x)} x ${"%.2f".format(transform.scale.y)}"
            GizmoMode.RECT -> "Resize"
        }
    }

    fun cycleMode(): GizmoMode {
        mode = when (mode) {
            GizmoMode.TRANSLATE -> GizmoMode.ROTATE
            GizmoMode.ROTATE -> GizmoMode.SCALE
            GizmoMode.SCALE -> GizmoMode.RECT
            GizmoMode.RECT -> GizmoMode.TRANSLATE
        }
        return mode
    }

    fun icon(): String = when (mode) {
        GizmoMode.TRANSLATE -> "✥"
        GizmoMode.ROTATE -> "⟳"
        GizmoMode.SCALE -> "⤢"
        GizmoMode.RECT -> "▭"
    }

    fun label(): String = when (mode) {
        GizmoMode.TRANSLATE -> "Move"
        GizmoMode.ROTATE -> "Rotate"
        GizmoMode.SCALE -> "Scale"
        GizmoMode.RECT -> "Rect"
    }
}
