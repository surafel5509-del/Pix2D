package com.pix2d.app

import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.pix2d.engine.core.Engine
import com.pix2d.engine.core.Pix2DView
import com.pix2d.editor.project.Project
import com.pix2d.editor.ui.Theme
import java.io.File

/**
 * Fullscreen runtime. Loads a project, starts its scene and hands the whole
 * screen to the engine with on-screen controls for touch devices.
 */
class PlayerActivity : AppCompatActivity() {

    private lateinit var engine: Engine
    private lateinit var view: Pix2DView
    private var overlay: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableFullscreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val projectPath = intent.getStringExtra(EXTRA_PROJECT_PATH)
        if (projectPath == null) { finish(); return }
        val project = Project.open(File(projectPath))
        if (project == null) { finish(); return }

        engine = Engine.get(this)
        engine.isEditorMode = false
        engine.settings = project.settings
        engine.assets.setProjectRoot(project.root)
        // Textures are GL objects: they are created after attachTo, on the render
        // thread, not here on the main thread.

        val scene = project.loadScene(project.settings.startScene)
            ?: project.sceneFiles().firstOrNull()?.let { project.loadScene(it.relativePath) }

        val container = FrameLayout(this)
        view = Pix2DView(this)
        container.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val exit = TextView(this).apply {
            text = "✕"
            setTextColor(Theme.TEXT)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            background = Theme.rounded(0x66000000, Theme.BORDER, 16f, 1f, this@PlayerActivity)
            setPadding(Theme.dp(this@PlayerActivity, 10f), Theme.dp(this@PlayerActivity, 6f),
                Theme.dp(this@PlayerActivity, 10f), Theme.dp(this@PlayerActivity, 6f))
            setOnClickListener { finish() }
        }
        container.addView(exit, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END).apply {
            setMargins(0, Theme.dp(this@PlayerActivity, 16f), Theme.dp(this@PlayerActivity, 16f), 0)
        })

        overlay = TextView(this).apply {
            setTextColor(Theme.WARNING)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(Theme.dp(this@PlayerActivity, 16f), Theme.dp(this@PlayerActivity, 16f),
                Theme.dp(this@PlayerActivity, 16f), Theme.dp(this@PlayerActivity, 16f))
            visibility = View.GONE
        }
        container.addView(overlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        setContentView(container)
        view.attachTo(engine)
        scene?.let { engine.setScene(it) }
        view.queueEvent {
            runCatching {
                engine.assets.preloadProjectTextures()
                engine.assets.preloadProjectAudio()
            }
        }

        com.pix2d.engine.input.VirtualControlLayout.configure(
            resources.displayMetrics.widthPixels.toFloat(),
            resources.displayMetrics.heightPixels.toFloat()
        )
        com.pix2d.engine.input.Input.useVirtualControls = true

        engine.onPlayStateChanged = { }
        view.post {
            engine.play()
            view.startGameLoop()
        }
    }

    private fun enableFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                )
        }
    }

    override fun onResume() { super.onResume(); if (this::view.isInitialized) view.onResume() }
    override fun onPause() { if (this::view.isInitialized) view.onPause(); if (this::engine.isInitialized) engine.pause(); super.onPause() }
    override fun onDestroy() {
        if (this::engine.isInitialized) { engine.stop(); engine.onPlayStateChanged = null }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PROJECT_PATH = com.pix2d.engine.core.RuntimeContract.EXTRA_PROJECT_PATH
    }
}
