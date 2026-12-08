package com.pix2d.editor.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Bottom strip of the Maker: the last user action on the left, live counters
 * (entities, fps, selection) on the right, and a console toggle at the edge.
 */
class StatusBarView(context: Context) : LinearLayout(context) {

    private val message = TextView(context).apply {
        setTextColor(Theme.TEXT_DIM)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        text = "Ready"
    }
    private val counters = TextView(context).apply {
        setTextColor(Theme.TEXT_FAINT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        text = ""
    }
    private val consoleToggle = TextView(context).apply {
        text = "\u2261"
        setTextColor(Theme.TEXT_DIM)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        gravity = Gravity.CENTER
        setPadding(Theme.dp(context, 10f), 0, Theme.dp(context, 10f), 0)
        isClickable = true
        setOnClickListener { onConsoleToggle?.invoke() }
    }

    var onConsoleToggle: (() -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Theme.SURFACE_ALT)
        setPadding(Theme.dp(context, 10f), 0, Theme.dp(context, 2f), 0)
        layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 24f))
        addView(message, LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(counters, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(consoleToggle, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(View(context).apply {
            layoutParams = LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Theme.BORDER)
        })
    }

    fun setStatus(text: String) {
        message.text = text
        message.setTextColor(Theme.TEXT_DIM)
    }

    fun setError(text: String) {
        message.text = text
        message.setTextColor(Theme.DANGER)
    }

    /** Right hand live counters: "12 entities · 60 fps · 1 selected". */
    fun setCounters(entityCount: Int, selected: Int, fps: Int) {
        counters.text = "$entityCount entities  ·  ${fps.coerceAtLeast(0)} fps" +
            if (selected > 0) "  ·  $selected selected" else ""
    }

    fun highlightConsole(active: Boolean) {
        consoleToggle.setTextColor(if (active) AndroidColor.WHITE else Theme.TEXT_DIM)
        consoleToggle.setBackgroundColor(if (active) Theme.ACCENT_DIM else AndroidColor.TRANSPARENT)
    }
}
