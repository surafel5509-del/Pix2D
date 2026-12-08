package com.pix2d.engine.input

import com.pix2d.engine.math.Vec2

/**
 * Headless input surface (tools/headless only). The device implementation reads
 * MotionEvent/KeyEvent; here scripts get a programmable fake so gameplay logic
 * such as a platformer controller can be exercised on a plain JVM.
 */
enum class KeyCode(val androidCode: Int) {
    NONE(0), BACK(4), TAB(61), ENTER(66), SPACE(62),
    LEFT(21), UP(19), RIGHT(22), DOWN(20),
    A(29), B(30), C(31), D(32), E(33), F(34), G(35), H(36), I(37), J(38),
    K(39), L(40), M(41), N(42), O(43), P(44), Q(45), R(46), S(47), T(48),
    U(49), V(50), W(51), X(52), Y(53), Z(54),
    NUM_0(7), NUM_1(8), NUM_2(9), NUM_3(10), NUM_4(11),
    NUM_5(12), NUM_6(13), NUM_7(14), NUM_8(15), NUM_9(16),
    SHIFT(59), CTRL(113), ALT(57),
    BUTTON_A(96), BUTTON_B(97), BUTTON_X(99), BUTTON_Y(100),
    DPAD_UP(19), DPAD_DOWN(20), DPAD_LEFT(21), DPAD_RIGHT(22);

    companion object {
        fun fromAndroid(code: Int): KeyCode = values().firstOrNull { it.androidCode == code } ?: NONE
    }
}

data class Touch(
    val id: Int = 0,
    var position: Vec2 = Vec2.ZERO,
    var startPosition: Vec2 = Vec2.ZERO,
    var phase: TouchPhase = TouchPhase.BEGAN,
    var delta: Vec2 = Vec2.ZERO
) {
    enum class TouchPhase { BEGAN, MOVED, ENDED, CANCELLED, STATIONARY }
    val isActive: Boolean get() = phase != TouchPhase.ENDED && phase != TouchPhase.CANCELLED
}

data class ButtonBinding(val name: String, val keys: List<KeyCode> = emptyList())

/** Programmable headless input state. */
object Input {
    private val down = HashSet<KeyCode>()
    private val pressed = HashSet<KeyCode>()
    private val released = HashSet<KeyCode>()
    private val touches = LinkedHashMap<Int, Touch>()
    private val virtualButtons = HashSet<String>()
    private val virtualButtonsPressed = HashSet<String>()
    private val axes = HashMap<String, Float>()
    private val bindings = HashMap<String, MutableList<KeyCode>>()

    var mousePosition: Vec2 = Vec2.ZERO
    var mouseDelta: Vec2 = Vec2.ZERO
    var scrollDelta: Float = 0f

    val touchCount: Int get() = touches.count { it.value.isActive }

    fun bindAxis(axisName: String, keys: List<KeyCode>) { bindings[axisName] = keys.toMutableList() }
    fun setAxis(axisName: String, value: Float) { axes[axisName] = value }

    fun isKeyDown(key: KeyCode): Boolean = down.contains(key) || axisFromKeys(key)
    fun isKeyPressed(key: KeyCode): Boolean = pressed.contains(key)
    fun isKeyReleased(key: KeyCode): Boolean = released.contains(key)
    fun isPressedButton(name: String): Boolean = virtualButtonsPressed.contains(name)
    fun isButtonPressed(name: String): Boolean = isPressedButton(name)
    fun isDownButton(name: String): Boolean = virtualButtons.contains(name)
    fun isButtonHeld(name: String): Boolean = virtualButtons.contains(name)
    fun getTouch(id: Int): Touch? = touches[id]?.takeIf { it.isActive }
    fun allTouches(): List<Touch> = touches.values.filter { it.isActive }

    fun getAxis(axisName: String): Float {
        axes[axisName]?.let { return it }
        var value = 0f
        when (axisName) {
            "Horizontal" -> {
                if (isKeyDown(KeyCode.LEFT) || isKeyDown(KeyCode.A)) value -= 1f
                if (isKeyDown(KeyCode.RIGHT) || isKeyDown(KeyCode.D)) value += 1f
            }
            "Vertical" -> {
                if (isKeyDown(KeyCode.DOWN) || isKeyDown(KeyCode.S)) value -= 1f
                if (isKeyDown(KeyCode.UP) || isKeyDown(KeyCode.W)) value += 1f
            }
        }
        return value.coerceIn(-1f, 1f)
    }

    // ---- programmable control surface (headless bench only) ----

    fun pressKey(key: KeyCode) { down.add(key); pressed.add(key) }
    fun holdKey(key: KeyCode) { down.add(key) }
    fun releaseKey(key: KeyCode) { down.remove(key); released.add(key) }

    fun pressButton(name: String) { virtualButtons.add(name); virtualButtonsPressed.add(name) }
    fun holdButton(name: String) { virtualButtons.add(name) }
    fun releaseButton(name: String) { virtualButtons.remove(name) }

    fun beginTouch(id: Int, position: Vec2) {
        touches[id] = Touch(id, position, position, Touch.TouchPhase.BEGAN, Vec2.ZERO)
    }
    fun moveTouch(id: Int, position: Vec2) {
        val touch = touches[id] ?: return
        touch.delta = position - touch.position
        touch.position = position
        touch.phase = Touch.TouchPhase.MOVED
    }
    fun endTouch(id: Int) {
        touches[id]?.phase = Touch.TouchPhase.ENDED
        touches.remove(id)
    }

    /** Called once per frame by the engine loop: clears one-shot edges. */
    fun endFrame() {
        pressed.clear()
        released.clear()
        virtualButtonsPressed.clear()
    }

    fun reset() {
        down.clear(); pressed.clear(); released.clear()
        touches.clear(); virtualButtons.clear(); virtualButtonsPressed.clear()
        axes.clear(); mouseDelta = Vec2.ZERO; scrollDelta = 0f
    }

    private fun axisFromKeys(key: KeyCode): Boolean {
        for ((_, keys) in bindings) if (keys.contains(key)) return true
        return false
    }
}
