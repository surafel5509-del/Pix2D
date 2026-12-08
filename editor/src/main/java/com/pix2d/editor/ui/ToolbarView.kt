package com.pix2d.editor.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.pix2d.editor.gizmo.GizmoMode

/**
 * The Maker top bar: scene name, tool selection, play controls, undo/redo,
 * gizmo mode, snap and the overflow menu. Always visible while editing.
 */
class ToolbarView(context: Context) : LinearLayout(context) {

    var onBack: (() -> Unit)? = null
    var onUndo: (() -> Unit)? = null
    var onRedo: (() -> Unit)? = null
    var onPlay: (() -> Unit)? = null
    var onPause: (() -> Unit)? = null
    var onStop: (() -> Unit)? = null
    var onSave: (() -> Unit)? = null
    var onTilePaint: (() -> Unit)? = null
    var onGizmoMode: ((GizmoMode) -> Unit)? = null
    var onToggleSnap: ((Boolean) -> Unit)? = null
    var onToggleGrid: ((Boolean) -> Unit)? = null
    var onToggleColliders: ((Boolean) -> Unit)? = null
    var onMenu: (() -> Unit)? = null
    var onSceneNameClick: (() -> Unit)? = null
    var onZoomIn: (() -> Unit)? = null
    var onZoomOut: (() -> Unit)? = null
    var onFrame: (() -> Unit)? = null
    var onBuildApk: (() -> Unit)? = null

    private val sceneNameView: TextView
    private val undoButton: TextView
    private val redoButton: TextView
    private val playButton: TextView
    private val pauseButton: TextView
    private val stopButton: TextView
    private val statusDot: TextView
    private val fpsView: TextView
    private val gizmoButtons = LinkedHashMap<GizmoMode, TextView>()
    private val snapButton: TextView
    private var isPlaying = false
    private var snapEnabled = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Theme.SURFACE)
        setPadding(Theme.dp(context, 6f), Theme.dp(context, 6f), Theme.dp(context, 6f), Theme.dp(context, 6f))
        elevation = Theme.dpF(context, 4f)

        val back = iconView("☰", 34f) { onMenu?.invoke() }
        addView(back)

        addView(View(context).apply { setBackgroundColor(Theme.BORDER) },
            LinearLayout.LayoutParams(1, Theme.dp(context, 24f)).apply {
                setMargins(Theme.dp(context, 6f), 0, Theme.dp(context, 6f), 0)
            })

        val nameColumn = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { onSceneNameClick?.invoke() }
        }
        statusDot = TextView(context).apply {
            text = "●"
            setTextColor(Theme.SUCCESS)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 8f)
            setPadding(0, 0, Theme.dp(context, 4f), 0)
        }
        val nameRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(statusDot)
        }
        sceneNameView = TextView(context).apply {
            text = "Untitled"
            setTextColor(Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        nameRow.addView(sceneNameView)
        nameColumn.addView(nameRow)
        val subtitle = TextView(context).apply {
            text = "Pix2D Maker"
            setTextColor(Theme.TEXT_FAINT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
        }
        nameColumn.addView(subtitle)
        addView(nameColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(Theme.dp(context, 4f), 0, Theme.dp(context, 4f), 0)
        })

        fpsView = TextView(context).apply {
            text = "60"
            setTextColor(Theme.TEXT_DIM)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            gravity = Gravity.CENTER
            setPadding(Theme.dp(context, 6f), 0, Theme.dp(context, 6f), 0)
        }
        addView(fpsView)

        undoButton = iconView("↶", 34f) { onUndo?.invoke() }
        redoButton = iconView("↷", 34f) { onRedo?.invoke() }
        addView(undoButton)
        addView(redoButton)

        addView(View(context).apply { setBackgroundColor(Theme.BORDER) },
            LinearLayout.LayoutParams(1, Theme.dp(context, 24f)).apply {
                setMargins(Theme.dp(context, 4f), 0, Theme.dp(context, 4f), 0)
            })

        playButton = iconView("▶", 36f, Theme.PLAY) { togglePlay() }
        pauseButton = iconView("❚❚", 34f) { onPause?.invoke() }
        stopButton = iconView("■", 34f) { onStop?.invoke() }
        pauseButton.visibility = View.GONE
        stopButton.visibility = View.GONE
        addView(playButton)
        addView(pauseButton)
        addView(stopButton)

        addView(View(context).apply { setBackgroundColor(Theme.BORDER) },
            LinearLayout.LayoutParams(1, Theme.dp(context, 24f)).apply {
                setMargins(Theme.dp(context, 4f), 0, Theme.dp(context, 4f), 0)
            })

        for (mode in GizmoMode.values()) {
            val button = iconView(iconFor(mode), 32f) {
                setGizmoMode(mode)
                onGizmoMode?.invoke(mode)
            }
            gizmoButtons[mode] = button
            addView(button)
        }
        snapButton = iconView("◈", 32f) {
            snapEnabled = !snapEnabled
            updateSnapVisual()
            onToggleSnap?.invoke(snapEnabled)
        }
        addView(snapButton)
        updateGizmoVisual(GizmoMode.TRANSLATE)

        addView(iconView("▦", 32f) { onTilePaint?.invoke() })
        addView(iconView("⤢", 32f) { onFrame?.invoke() })
        addView(iconView("＋", 32f) { onZoomIn?.invoke() })
        addView(iconView("−", 32f) { onZoomOut?.invoke() })
    }

    private fun togglePlay() {
        if (isPlaying) onStop?.invoke() else onPlay?.invoke()
    }

    private fun iconView(glyph: String, sizeDp: Float, tint: Int = AndroidColor.TRANSPARENT, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = glyph
            gravity = Gravity.CENTER
            setTextColor(if (tint != AndroidColor.TRANSPARENT) tint else Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            background = Theme.rounded(Theme.SURFACE_HIGH, null, 7f, 0f, context)
            layoutParams = LinearLayout.LayoutParams(Theme.dp(context, sizeDp), Theme.dp(context, sizeDp)).apply {
                setMargins(Theme.dp(context, 1.5f), 0, Theme.dp(context, 1.5f), 0)
            }
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun iconFor(mode: GizmoMode): String = when (mode) {
        GizmoMode.TRANSLATE -> "✥"
        GizmoMode.ROTATE -> "⟳"
        GizmoMode.SCALE -> "⤢"
        GizmoMode.RECT -> "▭"
    }

    fun setSceneName(name: String) {
        sceneNameView.text = name.substringAfterLast('/').substringBeforeLast('.')
    }

    fun setDirty(dirty: Boolean) {
        statusDot.setTextColor(if (dirty) Theme.WARNING else Theme.SUCCESS)
        statusDot.text = if (dirty) "●" else "●"
    }

    fun setPlaying(playing: Boolean, paused: Boolean = false) {
        isPlaying = playing
        playButton.visibility = if (playing) View.GONE else View.VISIBLE
        pauseButton.visibility = if (playing) View.VISIBLE else View.GONE
        stopButton.visibility = if (playing) View.VISIBLE else View.GONE
        pauseButton.setTextColor(if (paused) Theme.WARNING else Theme.TEXT)
        statusDot.setTextColor(if (playing) Theme.PLAY else Theme.SUCCESS)
        playButton.setTextColor(Theme.PLAY)
    }

    fun setUndoState(canUndo: Boolean, canRedo: Boolean) {
        undoButton.alpha = if (canUndo) 1f else 0.35f
        redoButton.alpha = if (canRedo) 1f else 0.35f
    }

    fun setGizmoMode(mode: GizmoMode) = updateGizmoVisual(mode)

    private fun updateGizmoVisual(mode: GizmoMode) {
        for ((key, button) in gizmoButtons) {
            button.background = Theme.rounded(if (key == mode) Theme.ACCENT_DIM else Theme.SURFACE_HIGH,
                if (key == mode) Theme.ACCENT else null, 7f, 1f, context)
            button.setTextColor(if (key == mode) AndroidColor.WHITE else Theme.TEXT_DIM)
        }
    }

    fun setSnapEnabled(enabled: Boolean) {
        snapEnabled = enabled
        updateSnapVisual()
    }

    private fun updateSnapVisual() {
        snapButton.background = Theme.rounded(if (snapEnabled) Theme.ACCENT_DIM else Theme.SURFACE_HIGH,
            if (snapEnabled) Theme.ACCENT else null, 7f, 1f, context)
        snapButton.setTextColor(if (snapEnabled) AndroidColor.WHITE else Theme.TEXT_DIM)
    }

    fun setFps(fps: Float) {
        fpsView.text = "${fps.toInt()}"
        fpsView.setTextColor(when {
            fps >= 50f -> Theme.SUCCESS
            fps >= 30f -> Theme.WARNING
            else -> Theme.DANGER
        })
    }
}
