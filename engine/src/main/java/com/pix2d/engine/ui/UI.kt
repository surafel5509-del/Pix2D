package com.pix2d.engine.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.pix2d.engine.math.Color
import com.pix2d.engine.math.MathUtils
import com.pix2d.engine.math.Rect
import com.pix2d.engine.math.Vec2

/**
 * Engine side UI retained-mode widget tree. The editor uses it for its own HUD,
 * games use it for menus. All coordinates are screen pixels (origin top-left).
 */
abstract class UIElement {
    var name: String = "UIElement"
    var position: Vec2 = Vec2.ZERO
    var size: Vec2 = Vec2(100f, 100f)
    var anchor: Vec2 = Vec2(0f, 0f)
    var pivot: Vec2 = Vec2(0.5f, 0.5f)
    var scale: Vec2 = Vec2.ONE
    var rotation: Float = 0f
    var isVisible: Boolean = true
    var isInteractable: Boolean = true
    var isEnabled: Boolean = true
    var parent: UIElement? = null
    var color: Color = Color.WHITE
    val children = mutableListOf<UIElement>()
    var texture: com.pix2d.engine.renderer.Texture? = null

    val worldPosition: Vec2 get() {
        var p = position
        var current = parent
        while (current != null) { p = p + current.position; current = current.parent }
        return p
    }

    val bounds: Rect get() {
        val p = worldPosition
        return Rect(p.x - size.x * pivot.x, p.y - size.y * pivot.y, size.x, size.y)
    }

    fun addChild(child: UIElement): UIElement { child.parent = this; children.add(child); return child }
    fun removeChild(child: UIElement) { child.parent = null; children.remove(child) }
    fun contains(point: Vec2): Boolean = bounds.contains(point)
    open fun update(dt: Float) { children.forEach { it.update(dt) } }
    open fun render(canvas: Canvas, paint: Paint) {
        if (!isVisible) return
        renderSelf(canvas, paint)
        children.forEach { it.render(canvas, paint) }
    }
    open fun renderSelf(canvas: Canvas, paint: Paint) {}
    open fun onClick() {}
    open fun onPointerDown(point: Vec2) {}
    open fun onPointerUp(point: Vec2) {}
    open fun onPointerMove(point: Vec2) {}
}

class Button : UIElement() {
    var text: String = "Button"
    var fontSize: Float = 16f
    var normalColor: Color = Color(0.18f, 0.47f, 0.92f, 1f)
    var hoverColor: Color = Color(0.26f, 0.56f, 1f, 1f)
    var pressedColor: Color = Color(0.12f, 0.38f, 0.78f, 1f)
    var disabledColor: Color = Color(0.4f, 0.4f, 0.45f, 0.6f)
    var textColor: Color = Color.WHITE
    var cornerRadius: Float = 6f
    var icon: String = ""
    var isHovered: Boolean = false
    var isPressed: Boolean = false
    var onClickListener: (() -> Unit)? = null

    override fun onClick() { if (isEnabled && isInteractable) onClickListener?.invoke() }
    override fun onPointerDown(point: Vec2) { if (isEnabled && contains(point)) isPressed = true }
    override fun onPointerUp(point: Vec2) {
        if (isEnabled && isPressed && contains(point)) onClick()
        isPressed = false
    }
    override fun onPointerMove(point: Vec2) { isHovered = contains(point) }
    fun currentColor(): Color = when {
        !isEnabled -> disabledColor
        isPressed -> pressedColor
        isHovered -> hoverColor
        else -> normalColor
    }
}

class Label : UIElement() {
    var text: String = ""
    var fontSize: Float = 16f
    var alignment: Alignment = Alignment.LEFT
    var lineSpacing: Float = 1.3f
    var backgroundColor: Color = Color.TRANSPARENT
    var wrap: Boolean = true
    enum class Alignment { LEFT, CENTER, RIGHT }
}

class Image : UIElement() {
    var preserveAspect: Boolean = true
    var fillMethod: FillMethod = FillMethod.SIMPLE
    enum class FillMethod { SIMPLE, SLICED, TILED }
}

class Panel : UIElement() {
    var backgroundColor: Color = Color(0.1f, 0.11f, 0.15f, 0.95f)
    var borderColor: Color = Color(0.24f, 0.26f, 0.32f, 1f)
    var borderWidth: Float = 1f
    var cornerRadius: Float = 8f
}

class Slider : UIElement() {
    var value: Float = 0f
    var minValue: Float = 0f
    var maxValue: Float = 1f
    var knobRadius: Float = 10f
    var onValueChanged: ((Float) -> Unit)? = null
    val normalizedValue: Float get() = MathUtils.inverseLerp(minValue, maxValue, value)
    fun setSliderValue(v: Float) {
        value = v.coerceIn(minValue, maxValue)
        if (maxValue > minValue) onValueChanged?.invoke(value)
    }
    fun setNormalized(t: Float) = setSliderValue(MathUtils.lerp(minValue, maxValue, t.coerceIn(0f, 1f)))
}

class Toggle : UIElement() {
    var isOn: Boolean = false
    var onLabel: String = "On"
    var offLabel: String = "Off"
    var onValueChanged: ((Boolean) -> Unit)? = null
    fun setValue(v: Boolean) { isOn = v; onValueChanged?.invoke(v) }
    fun toggle() = setValue(!isOn)
}

class ScrollView : UIElement() {
    var scrollPosition: Vec2 = Vec2.ZERO
    var contentSize: Vec2 = Vec2.ZERO
    var horizontalScroll: Boolean = true
    var verticalScroll: Boolean = true
    var scrollSensitivity: Float = 1f
    fun scroll(delta: Vec2) {
        scrollPosition = scrollPosition + delta * scrollSensitivity
        scrollPosition.x = scrollPosition.x.coerceIn(0f, maxOf(0f, contentSize.x - size.x))
        scrollPosition.y = scrollPosition.y.coerceIn(0f, maxOf(0f, contentSize.y - size.y))
    }
}

class LayoutGroup : UIElement() {
    var padding: Float = 6f
    var spacing: Float = 4f
    var orientation: Orientation = Orientation.VERTICAL
    var autoSize: Boolean = true
    enum class Orientation { HORIZONTAL, VERTICAL }

    override fun update(dt: Float) {
        var offset = padding
        for (child in children) {
            if (orientation == Orientation.VERTICAL) {
                child.position = Vec2(padding, offset)
                offset += child.size.y + spacing
            } else {
                child.position = Vec2(offset, padding)
                offset += child.size.x + spacing
            }
            child.update(dt)
        }
    }
}

class CanvasScaler {
    var mode: Mode = Mode.SCALE_WITH_SCREEN_SIZE
    var referenceResolution: Vec2 = Vec2(1080f, 1920f)
    var matchMode: MatchMode = MatchMode.MATCH_WIDTH_OR_HEIGHT
    var match: Float = 0.5f
    enum class Mode { CONSTANT_PIXEL_SIZE, CONSTANT_PHYSICAL_SIZE, SCALE_WITH_SCREEN_SIZE }
    enum class MatchMode { MATCH_WIDTH_OR_HEIGHT, MATCH_WIDTH, MATCH_HEIGHT }

    fun scaleFactor(screen: Vec2): Float = when (mode) {
        Mode.CONSTANT_PIXEL_SIZE, Mode.CONSTANT_PHYSICAL_SIZE -> 1f
        Mode.SCALE_WITH_SCREEN_SIZE -> {
            val scaleX = screen.x / referenceResolution.x.coerceAtLeast(1f)
            val scaleY = screen.y / referenceResolution.y.coerceAtLeast(1f)
            when (matchMode) {
                MatchMode.MATCH_WIDTH -> scaleX
                MatchMode.MATCH_HEIGHT -> scaleY
                MatchMode.MATCH_WIDTH_OR_HEIGHT -> MathUtils.lerp(scaleX, scaleY, match)
            }
        }
    }
}

class UIManager {
    val roots = mutableListOf<UIElement>()
    var canvasScaler: CanvasScaler = CanvasScaler()
    var screenSize: Vec2 = Vec2(1080f, 1920f)
    var captureInput: Boolean = false

    fun addRoot(element: UIElement): UIElement { roots.add(element); return element }
    fun removeRoot(element: UIElement) { roots.remove(element) }
    fun clear() { roots.clear() }
    fun update(dt: Float) { roots.forEach { it.update(dt) } }

    fun render(canvas: Canvas, paint: Paint) {
        roots.forEach { it.render(canvas, paint) }
    }

    fun handlePointerDown(point: Vec2): Boolean {
        for (root in roots.reversed()) if (dispatchDown(root, point)) return true
        return false
    }

    fun handlePointerUp(point: Vec2): Boolean {
        for (root in roots.reversed()) if (dispatchUp(root, point)) return true
        return false
    }

    fun handlePointerMove(point: Vec2) {
        roots.forEach { dispatchMove(it, point) }
    }

    private fun dispatchDown(element: UIElement, point: Vec2): Boolean {
        if (!element.isVisible) return false
        for (child in element.children.reversed()) if (dispatchDown(child, point)) return true
        if (element.isInteractable && element.contains(point)) { element.onPointerDown(point); return true }
        return false
    }

    private fun dispatchUp(element: UIElement, point: Vec2): Boolean {
        if (!element.isVisible) return false
        for (child in element.children.reversed()) if (dispatchUp(child, point)) return true
        if (element.isInteractable && element.contains(point)) { element.onPointerUp(point); return true }
        return false
    }

    private fun dispatchMove(element: UIElement, point: Vec2) {
        if (!element.isVisible) return
        element.onPointerMove(point)
        element.children.forEach { dispatchMove(it, point) }
    }
}

/** Renders UI element trees into a Bitmap (used by the editor inspector previews). */
object UIRenderer {
    fun renderToBitmap(uiManager: UIManager, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        uiManager.render(canvas, paint)
        return bitmap
    }
}
