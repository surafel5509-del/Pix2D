package com.pix2d.editor.ui

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Maker console: log, warnings and errors with timestamps, severity colouring
 * and a clear button. Hidden by default and toggled from the status bar.
 */
class ConsoleView(context: Context) : LinearLayout(context) {

    private val list = LinearLayout(context).apply { orientation = VERTICAL }
    private val empty = TextView(context).apply {
        text = "Console is empty.\nScript errors and build output appear here."
        setTextColor(Theme.TEXT_FAINT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setPadding(Theme.dp(context, 12f), Theme.dp(context, 10f), Theme.dp(context, 12f), Theme.dp(context, 10f))
    }
    private val stack = LinearLayout(context).apply {
        orientation = VERTICAL
        addView(list, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(empty, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    private val listScroll = ScrollView(context).apply {
        isFillViewport = true
        addView(stack, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    private var count = 0

    enum class Level(val label: String) { INFO("INFO"), WARN("WARN"), ERROR("ERROR") }

    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.SURFACE)

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 5f), Theme.dp(context, 6f), Theme.dp(context, 5f))
            setBackgroundColor(Theme.SURFACE_ALT)
        }
        header.addView(Theme.text(context, "CONSOLE", 11f, Theme.TEXT_DIM).apply { letterSpacing = 0.12f },
            LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(Theme.text(context, "Clear", 11f, Theme.ACCENT).apply {
            setPadding(Theme.dp(context, 8f), Theme.dp(context, 2f), Theme.dp(context, 8f), Theme.dp(context, 2f))
            setOnClickListener { clear() }
        })
        header.addView(Theme.text(context, "\u2715", 13f, Theme.TEXT_DIM).apply {
            setPadding(Theme.dp(context, 8f), Theme.dp(context, 2f), Theme.dp(context, 8f), Theme.dp(context, 2f))
            setOnClickListener { onClose?.invoke() }
        })
        addView(header, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 30f)))

        // Horizontal scroll keeps long script errors readable on a phone.
        val hScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(listScroll, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        addView(hScroll, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        updateEmptyState()
    }

    var onClose: (() -> Unit)? = null

    fun append(message: String, level: Level = Level.INFO) {
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date())
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 3f), Theme.dp(context, 10f), Theme.dp(context, 3f))
        }
        val color = when (level) {
            Level.INFO -> Theme.TEXT_DIM
            Level.WARN -> Theme.WARNING
            Level.ERROR -> Theme.DANGER
        }
        row.addView(Theme.text(context, stamp, 10f, Theme.TEXT_FAINT).apply {
            setPadding(0, 0, Theme.dp(context, 8f), 0)
        })
        row.addView(Theme.text(context, message, 11.5f, color))
        list.addView(row)
        count++
        updateEmptyState()
        listScroll.post { listScroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    fun warn(message: String) = append(message, Level.WARN)
    fun error(message: String) = append(message, Level.ERROR)

    fun clear() {
        list.removeAllViews()
        count = 0
        updateEmptyState()
    }

    private fun updateEmptyState() {
        empty.visibility = if (count == 0) VISIBLE else GONE
    }
}
