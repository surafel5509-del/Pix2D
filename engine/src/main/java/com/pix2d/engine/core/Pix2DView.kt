package com.pix2d.engine.core

import android.content.Context
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import com.pix2d.engine.input.Input
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Ready to drop in GLSurfaceView hosting the Pix2D engine.
 *
 * Two usage modes:
 *  - `Pix2DView(context)` then `attachTo(engine)` for editor / player hosts.
 *  - `Pix2DView(context, engine, onFrame)` for full game screens.
 *
 * The view forwards touch and key input to the engine and requests continuous
 * rendering while playing, on-demand rendering while editing.
 */
class Pix2DView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    var engine: Engine? = null
        private set
    var onFrameRendered: ((Float) -> Unit)? = null
    var continuousRendering: Boolean = false
        private set

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        isFocusable = true
        isFocusableInTouchMode = true
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun attachTo(engine: Engine) {
        this.engine = engine
        engine.requestRender = { requestRender() }
        setRenderer(EngineRendererAdapter(engine) { onFrameRendered?.invoke(engine.getFps()) })
        renderMode = RENDERMODE_WHEN_DIRTY
        requestRender()
    }

    fun startGameLoop() {
        continuousRendering = true
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun stopGameLoop() {
        continuousRendering = false
        renderMode = RENDERMODE_WHEN_DIRTY
        requestRender()
    }

    fun setTargetFps(fps: Int) {
        // 0 = unlocked
        if (fps <= 0) return
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        Input.handleMotionEvent(event)
        engine?.requestRender?.invoke()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val handled = Input.handleKeyEvent(event, true)
        engine?.requestRender?.invoke()
        return handled || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val handled = Input.handleKeyEvent(event, false)
        engine?.requestRender?.invoke()
        return handled || super.onKeyUp(keyCode, event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (Input.handleMotionEvent(event)) {
            engine?.requestRender?.invoke()
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onPause() {
        if (continuousRendering) stopGameLoop()
        super.onPause()
    }

    private class EngineRendererAdapter(
        private val engine: Engine,
        private val onFrame: () -> Unit
    ) : GLSurfaceView.Renderer {
        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            engine.initialize()
            engine.onSurfaceCreated()
        }
        override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
            engine.onSurfaceChanged(width, height)
        }
        override fun onDrawFrame(gl: GL10?) {
            // frame() traps per-frame failures; a broken scene shows an error
            // instead of taking the app down mid-session.
            engine.frame()
            onFrame()
        }
    }
}
