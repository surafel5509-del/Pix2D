package com.pix2d.engine.input

import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.pix2d.engine.math.Vec2

enum class KeyCode {
    W, A, S, D, Q, E, R, F, T, Y, U, I, O, P, G, H, J, K, L, Z, X, C, V, B, N, M,
    UP, DOWN, LEFT, RIGHT,
    SPACE, ENTER, ESCAPE, TAB, SHIFT, CTRL, ALT, BACKSPACE, DELETE, INSERT, HOME, END, PAGE_UP, PAGE_DOWN,
    ZERO, ONE, TWO, THREE, FOUR, FIVE, SIX, SEVEN, EIGHT, NINE,
    F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12,
    MINUS, EQUALS, LEFT_BRACKET, RIGHT_BRACKET, SEMICOLON, APOSTROPHE, COMMA, PERIOD, SLASH, BACKSLASH, GRAVE,
    UNKNOWN;

    companion object {
        fun fromAndroid(keyCode: Int): KeyCode = when (keyCode) {
            KeyEvent.KEYCODE_W -> W; KeyEvent.KEYCODE_A -> A; KeyEvent.KEYCODE_S -> S; KeyEvent.KEYCODE_D -> D
            KeyEvent.KEYCODE_Q -> Q; KeyEvent.KEYCODE_E -> E; KeyEvent.KEYCODE_R -> R; KeyEvent.KEYCODE_F -> F
            KeyEvent.KEYCODE_T -> T; KeyEvent.KEYCODE_Y -> Y; KeyEvent.KEYCODE_U -> U; KeyEvent.KEYCODE_I -> I
            KeyEvent.KEYCODE_O -> O; KeyEvent.KEYCODE_P -> P; KeyEvent.KEYCODE_G -> G; KeyEvent.KEYCODE_H -> H
            KeyEvent.KEYCODE_J -> J; KeyEvent.KEYCODE_K -> K; KeyEvent.KEYCODE_L -> L; KeyEvent.KEYCODE_Z -> Z
            KeyEvent.KEYCODE_X -> X; KeyEvent.KEYCODE_C -> C; KeyEvent.KEYCODE_V -> V; KeyEvent.KEYCODE_B -> B
            KeyEvent.KEYCODE_N -> N; KeyEvent.KEYCODE_M -> M
            KeyEvent.KEYCODE_DPAD_UP -> UP; KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> LEFT; KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
            KeyEvent.KEYCODE_SPACE -> SPACE; KeyEvent.KEYCODE_ENTER -> ENTER
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> ESCAPE
            KeyEvent.KEYCODE_TAB -> TAB; KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> SHIFT
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> CTRL
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> ALT
            KeyEvent.KEYCODE_DEL -> BACKSPACE; KeyEvent.KEYCODE_FORWARD_DEL -> DELETE
            KeyEvent.KEYCODE_MOVE_HOME -> HOME; KeyEvent.KEYCODE_MOVE_END -> END
            KeyEvent.KEYCODE_PAGE_UP -> PAGE_UP; KeyEvent.KEYCODE_PAGE_DOWN -> PAGE_DOWN
            KeyEvent.KEYCODE_0 -> ZERO; KeyEvent.KEYCODE_1 -> ONE; KeyEvent.KEYCODE_2 -> TWO
            KeyEvent.KEYCODE_3 -> THREE; KeyEvent.KEYCODE_4 -> FOUR; KeyEvent.KEYCODE_5 -> FIVE
            KeyEvent.KEYCODE_6 -> SIX; KeyEvent.KEYCODE_7 -> SEVEN; KeyEvent.KEYCODE_8 -> EIGHT
            KeyEvent.KEYCODE_9 -> NINE
            KeyEvent.KEYCODE_F1 -> F1; KeyEvent.KEYCODE_F2 -> F2; KeyEvent.KEYCODE_F3 -> F3
            KeyEvent.KEYCODE_F4 -> F4; KeyEvent.KEYCODE_F5 -> F5; KeyEvent.KEYCODE_F6 -> F6
            KeyEvent.KEYCODE_F7 -> F7; KeyEvent.KEYCODE_F8 -> F8; KeyEvent.KEYCODE_F9 -> F9
            KeyEvent.KEYCODE_F10 -> F10; KeyEvent.KEYCODE_F11 -> F11; KeyEvent.KEYCODE_F12 -> F12
            KeyEvent.KEYCODE_MINUS -> MINUS; KeyEvent.KEYCODE_EQUALS -> EQUALS
            KeyEvent.KEYCODE_LEFT_BRACKET -> LEFT_BRACKET; KeyEvent.KEYCODE_RIGHT_BRACKET -> RIGHT_BRACKET
            KeyEvent.KEYCODE_SEMICOLON -> SEMICOLON; KeyEvent.KEYCODE_APOSTROPHE -> APOSTROPHE
            KeyEvent.KEYCODE_COMMA -> COMMA; KeyEvent.KEYCODE_PERIOD -> PERIOD
            KeyEvent.KEYCODE_SLASH -> SLASH; KeyEvent.KEYCODE_BACKSLASH -> BACKSLASH
            KeyEvent.KEYCODE_GRAVE -> GRAVE
            else -> UNKNOWN
        }
        fun fromChar(c: Char): KeyCode = when (c.uppercaseChar()) {
            'W' -> W; 'A' -> A; 'S' -> S; 'D' -> D; 'Q' -> Q; 'E' -> E; 'R' -> R; 'F' -> F
            'T' -> T; 'Y' -> Y; 'U' -> U; 'I' -> I; 'O' -> O; 'P' -> P; 'G' -> G; 'H' -> H
            'J' -> J; 'K' -> K; 'L' -> L; 'Z' -> Z; 'X' -> X; 'C' -> C; 'V' -> V; 'B' -> B
            'N' -> N; 'M' -> M; else -> UNKNOWN
        }
    }
}

data class Touch(
    val id: Int,
    var position: Vec2,
    var previousPosition: Vec2,
    var startPosition: Vec2,
    var delta: Vec2,
    var phase: Phase,
    var pressure: Float = 1f,
    var downTime: Long = 0L
) {
    enum class Phase { BEGAN, MOVED, STATIONARY, ENDED, CANCELED }
    val isActive: Boolean get() = phase != Phase.ENDED && phase != Phase.CANCELED
    val dragDistance: Float get() = position.distance(startPosition)
    val dragDirection: Vec2 get() = (position - startPosition).normalized()
}

/**
 * Global input state. Coordinates are screen pixels with origin top-left,
 * converted to world space by the camera when needed.
 */
object Input {
    private val keysDown = HashSet<KeyCode>()
    private val keysPressedThisFrame = HashSet<KeyCode>()
    private val keysReleasedThisFrame = HashSet<KeyCode>()
    private val touches = LinkedHashMap<Int, Touch>()
    private val touchesBegan = HashSet<Int>()
    private val touchesEnded = HashSet<Int>()

    var mousePosition: Vec2 = Vec2.ZERO
    var mouseDelta: Vec2 = Vec2.ZERO
    var scrollDelta: Float = 0f
    var isMouseDown: Boolean = false
    var isMousePressed: Boolean = false
    var isMouseReleased: Boolean = false
    var touchCount: Int = 0
    var screenWidth: Float = 1080f
    var screenHeight: Float = 1920f
    var isUsingGamepad: Boolean = false

    // Gamepad / virtual joystick
    var leftStick: Vec2 = Vec2.ZERO
    var rightStick: Vec2 = Vec2.ZERO
    var leftTrigger: Float = 0f
    var rightTrigger: Float = 0f

    // Virtual controls drawn by the editor / game template
    val virtualJoystick: VirtualJoystick = VirtualJoystick()
    val virtualButtons: MutableList<VirtualButton> = mutableListOf()

    var useVirtualControls: Boolean = false

    class VirtualJoystick {
        var isEnabled: Boolean = true
        var center: Vec2 = Vec2(220f, 1500f)
        var radius: Float = 140f
        var knobPosition: Vec2 = Vec2(220f, 1500f)
        var activeTouchId: Int = -1
        val value: Vec2 get() = (knobPosition - center) / radius
        val isActive: Boolean get() = activeTouchId >= 0
        fun handleTouch(touch: Touch) {
            if (touch.phase == Touch.Phase.BEGAN && touch.position.distance(center) < radius * 1.8f) {
                activeTouchId = touch.id
            }
            if (touch.id == activeTouchId) {
                val delta = touch.position - center
                knobPosition = if (delta.length() > radius) center + delta.normalized() * radius else touch.position
                if (!touch.isActive) { activeTouchId = -1; knobPosition = center }
            }
        }
        fun reset() { activeTouchId = -1; knobPosition = center }
    }

    class VirtualButton(val id: String, var center: Vec2, var radius: Float, var label: String = "") {
        var isPressed: Boolean = false
        var isHeld: Boolean = false
        var activeTouchId: Int = -1
        fun handleTouch(touch: Touch) {
            if (touch.phase == Touch.Phase.BEGAN && touch.position.distance(center) <= radius) {
                activeTouchId = touch.id
                isPressed = true
                isHeld = true
            }
            if (touch.id == activeTouchId && touch.phase == Touch.Phase.ENDED) {
                activeTouchId = -1
                isHeld = false
            }
        }
    }

    fun isKeyDown(key: KeyCode): Boolean = keysDown.contains(key)
    fun isKeyPressed(key: KeyCode): Boolean = keysPressedThisFrame.contains(key)
    fun isKeyReleased(key: KeyCode): Boolean = keysReleasedThisFrame.contains(key)
    fun getKeysDown(): Set<KeyCode> = keysDown

    fun getAxisHorizontal(): Float {
        var value = 0f
        if (isKeyDown(KeyCode.A) || isKeyDown(KeyCode.LEFT)) value -= 1f
        if (isKeyDown(KeyCode.D) || isKeyDown(KeyCode.RIGHT)) value += 1f
        if (useVirtualControls && virtualJoystick.isEnabled) value += virtualJoystick.value.x
        value += leftStick.x
        if (isPressedButton("Left")) value -= 1f
        if (isPressedButton("Right")) value += 1f
        return value.coerceIn(-1f, 1f)
    }

    fun getAxisVertical(): Float {
        var value = 0f
        if (isKeyDown(KeyCode.W) || isKeyDown(KeyCode.UP)) value += 1f
        if (isKeyDown(KeyCode.S) || isKeyDown(KeyCode.DOWN)) value -= 1f
        if (useVirtualControls && virtualJoystick.isEnabled) value += virtualJoystick.value.y
        value += leftStick.y
        if (isPressedButton("Up")) value += 1f
        if (isPressedButton("Down")) value -= 1f
        return value.coerceIn(-1f, 1f)
    }

    /** Unity style: "Horizontal" / "Vertical". */
    fun getAxis(axis: String = "Horizontal"): Float = when (axis.lowercase()) {
        "horizontal", "mouse x", "x" -> getAxisHorizontal()
        "vertical", "mouse y", "y" -> getAxisVertical()
        else -> 0f
    }
    fun getAxisRaw(axis: String = "Horizontal"): Float = getAxis(axis)

    fun isButtonPressed(button: String): Boolean = isPressedButton(button)

    fun isPressedButton(button: String): Boolean {
        virtualButtons.firstOrNull { it.label.equals(button, true) || it.id.equals(button, true) }
            ?.let { return it.isHeld || it.isPressed }
        return false
    }
    fun isDownButton(button: String): Boolean {
        virtualButtons.firstOrNull { it.label.equals(button, true) || it.id.equals(button, true) }
            ?.let { return it.isHeld }
        return false
    }
    fun isReleasedButton(button: String): Boolean {
        virtualButtons.firstOrNull { it.label.equals(button, true) || it.id.equals(button, true) }
            ?.let { return it.isPressed }
        return false
    }

    fun getTouch(id: Int = 0): Touch? = touches.values.firstOrNull { it.id == id }
    fun getTouches(): List<Touch> = touches.values.toList()
    fun getPrimaryTouch(): Touch? = touches.values.firstOrNull()
    fun isTouchBegan(id: Int = 0): Boolean = touchesBegan.contains(id)
    fun isTouchEnded(id: Int = 0): Boolean = touchesEnded.contains(id)
    fun isAnyTouchBegan(): Boolean = touchesBegan.isNotEmpty()
    fun isAnyTouchEnded(): Boolean = touchesEnded.isNotEmpty()

    fun addVirtualButton(id: String, x: Float, y: Float, radius: Float, label: String = ""): VirtualButton {
        val button = VirtualButton(id, Vec2(x, y), radius, label)
        virtualButtons.add(button)
        return button
    }

    fun handleMotionEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
            return handleGamepadEvent(event)
        }
        val action = event.actionMasked
        val pointerIndex = event.actionIndex
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val id = event.getPointerId(pointerIndex)
                val position = Vec2(event.getX(pointerIndex), event.getY(pointerIndex))
                val touch = Touch(id, position, position, position, Vec2.ZERO, Touch.Phase.BEGAN,
                    event.getPressure(pointerIndex), System.currentTimeMillis())
                touches[id] = touch
                touchesBegan.add(id)
                touchCount = touches.size
                mousePosition = position
                isMouseDown = true
                isMousePressed = true
                if (useVirtualControls) {
                    virtualJoystick.handleTouch(touch)
                    virtualButtons.forEach { it.handleTouch(touch) }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    val position = Vec2(event.getX(i), event.getY(i))
                    val existing = touches[id]
                    if (existing != null) {
                        existing.previousPosition = existing.position
                        existing.position = position
                        existing.delta = position - existing.previousPosition
                        existing.phase = Touch.Phase.MOVED
                        existing.pressure = event.getPressure(i)
                        if (useVirtualControls) {
                            virtualJoystick.handleTouch(existing)
                            virtualButtons.forEach { it.handleTouch(existing) }
                        }
                    } else {
                        touches[id] = Touch(id, position, position, position, Vec2.ZERO, Touch.Phase.MOVED)
                        touchesBegan.add(id)
                    }
                }
                val newMouse = Vec2(event.getX(0), event.getY(0))
                mouseDelta = newMouse - mousePosition
                mousePosition = newMouse
                touchCount = touches.size
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val id = event.getPointerId(pointerIndex)
                touches[id]?.let { touch ->
                    touch.phase = if (action == MotionEvent.ACTION_CANCEL) Touch.Phase.CANCELED else Touch.Phase.ENDED
                    if (useVirtualControls) {
                        virtualJoystick.handleTouch(touch)
                        virtualButtons.forEach { it.handleTouch(touch) }
                    }
                }
                touchesEnded.add(id)
                touches.remove(id)
                touchCount = touches.size
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    isMouseDown = false
                    isMouseReleased = true
                }
                return true
            }
        }
        return false
    }

    fun handleKeyEvent(event: KeyEvent, isDown: Boolean): Boolean {
        val key = KeyCode.fromAndroid(event.keyCode)
        if (key == KeyCode.UNKNOWN) return false
        if (isDown) {
            if (event.repeatCount == 0) {
                if (!keysDown.contains(key)) keysPressedThisFrame.add(key)
                keysDown.add(key)
            }
        } else {
            keysDown.remove(key)
            keysReleasedThisFrame.add(key)
        }
        return true
    }

    fun handleGamepadEvent(event: MotionEvent): Boolean {
        isUsingGamepad = true
        leftStick = Vec2(event.getAxisValue(MotionEvent.AXIS_X), -event.getAxisValue(MotionEvent.AXIS_Y))
        rightStick = Vec2(event.getAxisValue(MotionEvent.AXIS_Z), -event.getAxisValue(MotionEvent.AXIS_RZ))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            leftTrigger = event.getAxisValue(MotionEvent.AXIS_LTRIGGER)
            rightTrigger = event.getAxisValue(MotionEvent.AXIS_RTRIGGER)
        }
        if (leftStick.length() < 0.12f) leftStick = Vec2.ZERO
        if (rightStick.length() < 0.12f) rightStick = Vec2.ZERO
        return true
    }

    /** Called once at the end of every frame by the engine. */
    fun update() {
        keysPressedThisFrame.clear()
        keysReleasedThisFrame.clear()
        touchesBegan.clear()
        touchesEnded.clear()
        isMousePressed = false
        isMouseReleased = false
        mouseDelta = Vec2.ZERO
        scrollDelta = 0f
        for (touch in touches.values) {
            if (touch.phase == Touch.Phase.BEGAN) touch.phase = Touch.Phase.STATIONARY
            touch.delta = Vec2.ZERO
        }
        for (button in virtualButtons) button.isPressed = false
        // Drop gamepad state slowly so stick releases register
        leftStick *= 0.85f
        rightStick *= 0.85f
    }

    fun reset() {
        keysDown.clear(); keysPressedThisFrame.clear(); keysReleasedThisFrame.clear()
        touches.clear(); touchesBegan.clear(); touchesEnded.clear()
        mousePosition = Vec2.ZERO; mouseDelta = Vec2.ZERO
        isMouseDown = false; isMousePressed = false; isMouseReleased = false
        touchCount = 0; leftStick = Vec2.ZERO; rightStick = Vec2.ZERO
        virtualJoystick.reset()
        virtualButtons.forEach { it.isHeld = false; it.isPressed = false; it.activeTouchId = -1 }
    }

    fun isGamepadConnected(): Boolean = InputDevice.getDeviceIds().any { id ->
        val device = InputDevice.getDevice(id) ?: return@any false
        (device.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (device.sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }
}

/** Helper to drive virtual controls layout from the active screen size. */
object VirtualControlLayout {
    fun configure(screenWidth: Float, screenHeight: Float) {
        Input.screenWidth = screenWidth
        Input.screenHeight = screenHeight
        Input.virtualJoystick.center = Vec2(screenWidth * 0.16f, screenHeight * 0.78f)
        Input.virtualJoystick.radius = screenWidth * 0.115f
        Input.virtualJoystick.knobPosition = Input.virtualJoystick.center
        Input.virtualButtons.clear()
        val buttonRadius = screenWidth * 0.075f
        Input.addVirtualButton("jump", screenWidth * 0.87f, screenHeight * 0.72f, buttonRadius, "Jump")
        Input.addVirtualButton("action", screenWidth * 0.76f, screenHeight * 0.84f, buttonRadius * 0.85f, "Action")
    }
}
