package com.pix2d.editor.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup

import android.widget.EditText
import android.widget.FrameLayout

import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/**
 * Central place for the Maker's look and feel. A single dark, high density
 * tool theme, matching desktop editors: 44dp rows, 1dp separators, accent blue.
 */
object Theme {
    val BACKGROUND = AndroidColor.parseColor("#14161C")
    val SURFACE = AndroidColor.parseColor("#1B1E26")
    val SURFACE_ALT = AndroidColor.parseColor("#21252F")
    val SURFACE_HIGH = AndroidColor.parseColor("#2A2F3B")
    val BORDER = AndroidColor.parseColor("#323846")
    val ACCENT = AndroidColor.parseColor("#3D8BFF")
    val ACCENT_DIM = AndroidColor.parseColor("#264F8F")
    val TEXT = AndroidColor.parseColor("#EAF0F8")
    val TEXT_DIM = AndroidColor.parseColor("#93A0B4")
    val TEXT_FAINT = AndroidColor.parseColor("#6B7789")
    val SUCCESS = AndroidColor.parseColor("#4ECB71")
    val WARNING = AndroidColor.parseColor("#FFC24B")
    val DANGER = AndroidColor.parseColor("#FF5F5F")
    val PLAY = AndroidColor.parseColor("#31D07B")
    val PAUSE = AndroidColor.parseColor("#FFC24B")
    val STOP = AndroidColor.parseColor("#FF5F5F")

    fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

    fun dpF(context: Context, value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics)
    // ---- Builder helpers, so the editor UI stays terse and consistent ----

    fun row(context: Context, orientation: Int = LinearLayout.HORIZONTAL): LinearLayout =
        LinearLayout(context).apply {
            this.orientation = orientation
            gravity = Gravity.CENTER_VERTICAL
        }

    fun column(context: Context): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun text(context: Context, value: String, size: Float = 13f, color: Int = Theme.TEXT): TextView =
        TextView(context).apply {
            text = value
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setPadding(0, 0, 0, 0)
            includeFontPadding = false
        }

    fun label(context: Context, value: String): TextView = text(context, value, 11f, Theme.TEXT_DIM)

    fun sectionHeader(context: Context, title: String, action: String? = null, onAction: (() -> Unit)? = null): LinearLayout {
        val container = row(context)
        container.setPadding(Theme.dp(context, 10f), Theme.dp(context, 8f), Theme.dp(context, 6f), Theme.dp(context, 6f))
        container.background = solid(Theme.SURFACE_ALT)
        val titleView = text(context, title.uppercase(), 11f, Theme.TEXT_DIM).apply {
            letterSpacing = 0.12f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        container.addView(titleView)
        if (action != null && onAction != null) {
            val button = text(context, action, 11f, Theme.ACCENT).apply {
                setPadding(Theme.dp(context, 6f), Theme.dp(context, 2f), Theme.dp(context, 6f), Theme.dp(context, 2f))
                setOnClickListener { onAction() }
            }
            container.addView(button)
        }
        return container
    }

    fun solid(color: Int, radiusDp: Float = 6f, context: Context? = null): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.setColor(color)
        if (context != null) drawable.cornerRadius = Theme.dpF(context, radiusDp)
        return drawable
    }

    fun rounded(
        fill: Int,
        stroke: Int? = null,
        radiusDp: Float = 6f,
        strokeWidthDp: Float = 1f,
        context: Context
    ): GradientDrawable {
        val drawable = GradientDrawable()
        drawable.setColor(fill)
        drawable.cornerRadius = Theme.dpF(context, radiusDp)
        if (stroke != null) drawable.setStroke(Theme.dp(context, strokeWidthDp).coerceAtLeast(1), stroke)
        return drawable
    }

    fun iconButton(context: Context, glyph: String, sizeDp: Float = 38f, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = glyph
            gravity = Gravity.CENTER
            setTextColor(Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            layoutParams = LinearLayout.LayoutParams(Theme.dp(context, sizeDp), Theme.dp(context, sizeDp))
            background = rounded(Theme.SURFACE_HIGH, Theme.BORDER, 8f, 1f, context)
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun actionButton(context: Context, label: String, filled: Boolean = false, color: Int = Theme.ACCENT, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(if (filled) AndroidColor.WHITE else Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(Theme.dp(context, 12f), Theme.dp(context, 8f), Theme.dp(context, 12f), Theme.dp(context, 8f))
            background = rounded(if (filled) color else Theme.SURFACE_HIGH, if (filled) null else Theme.BORDER, 8f, 1f, context)
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun divider(context: Context, vertical: Boolean = false): View =
        View(context).apply {
            setBackgroundColor(Theme.BORDER)
            layoutParams = if (vertical)
                LinearLayout.LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT)
            else LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        }

    fun field(
        context: Context,
        value: String,
        hint: String = "",
        numeric: Boolean = false,
        onChanged: (String) -> Unit
    ): EditText = EditText(context).apply {
        setText(value)
        this.hint = hint
        setTextColor(Theme.TEXT)
        setHintTextColor(Theme.TEXT_FAINT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        setSingleLine(true)
        setPadding(Theme.dp(context, 8f), Theme.dp(context, 6f), Theme.dp(context, 8f), Theme.dp(context, 6f))
        background = rounded(Theme.SURFACE, Theme.BORDER, 6f, 1f, context)
        inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        else InputType.TYPE_CLASS_TEXT
        setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) onChanged(text.toString())
        }
        setOnEditorActionListener { _, _, _ -> onChanged(text.toString()); true }
    }

    /** A labelled row with a compact numeric field, used all over the inspector. */
    fun propertyRow(context: Context, label: String, value: String, numeric: Boolean = true, onChanged: (String) -> Unit): LinearLayout {
        val row = row(context)
        row.setPadding(Theme.dp(context, 10f), Theme.dp(context, 3f), Theme.dp(context, 10f), Theme.dp(context, 3f))
        val labelView = text(context, label, 12f, Theme.TEXT_DIM)
        row.addView(labelView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.45f))
        val field = field(context, value, numeric = numeric, onChanged = onChanged)
        row.addView(field, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.55f))
        return row
    }

    fun vec2Row(context: Context, label: String, x: Float, y: Float, onChanged: (Float, Float) -> Unit): LinearLayout {
        val row = row(context)
        row.setPadding(Theme.dp(context, 10f), Theme.dp(context, 3f), Theme.dp(context, 10f), Theme.dp(context, 3f))
        val labelView = text(context, label, 12f, Theme.TEXT_DIM)
        row.addView(labelView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.3f))
        var currentX = x
        var currentY = y
        val fieldX = field(context, format(x), numeric = true) { value ->
            value.toFloatOrNull()?.let { currentX = it; onChanged(currentX, currentY) }
        }
        val fieldY = field(context, format(y), numeric = true) { value ->
            value.toFloatOrNull()?.let { currentY = it; onChanged(currentX, currentY) }
        }
        val xWrap = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(text(context, "X", 11f, Theme.TEXT_FAINT).apply {
                setPadding(0, 0, Theme.dp(context, 4f), 0)
            })
            addView(fieldX, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        val yWrap = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(text(context, "Y", 11f, Theme.TEXT_FAINT).apply {
                setPadding(Theme.dp(context, 6f), 0, Theme.dp(context, 4f), 0)
            })
            addView(fieldY, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        row.addView(xWrap, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        row.addView(yWrap, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.35f))
        return row
    }

    fun sliderRow(context: Context, label: String, value: Float, min: Float, max: Float, onChanged: (Float) -> Unit): LinearLayout {
        val column = column(context)
        column.setPadding(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
        val header = row(context)
        header.addView(text(context, label, 12f, Theme.TEXT_DIM), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val valueView = text(context, format(value), 12f, Theme.TEXT)
        header.addView(valueView)
        column.addView(header)
        val seek = SeekBar(context)
        seek.max = 1000
        seek.progress = (((value - min) / (max - min).coerceAtLeast(0.0001f)) * 1000f).toInt().coerceIn(0, 1000)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val v = min + (progress / 1000f) * (max - min)
                valueView.text = format(v)
                onChanged(v)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        column.addView(seek, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 28f)))
        return column
    }

    fun toggleRow(context: Context, label: String, value: Boolean, onChanged: (Boolean) -> Unit): LinearLayout {
        val row = row(context)
        row.setPadding(Theme.dp(context, 10f), Theme.dp(context, 6f), Theme.dp(context, 10f), Theme.dp(context, 6f))
        row.addView(text(context, label, 12f, Theme.TEXT_DIM), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        var current = value
        val toggle = TextView(context).apply {
            text = if (current) "ON" else "OFF"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(if (current) AndroidColor.WHITE else Theme.TEXT_DIM)
            background = rounded(if (current) Theme.ACCENT else Theme.SURFACE, Theme.BORDER, 10f, 1f, context)
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
            isClickable = true
            setOnClickListener {
                current = !current
                text = if (current) "ON" else "OFF"
                setTextColor(if (current) AndroidColor.WHITE else Theme.TEXT_DIM)
                background = rounded(if (current) Theme.ACCENT else Theme.SURFACE, Theme.BORDER, 10f, 1f, context)
                onChanged(current)
            }
        }
        row.addView(toggle)
        return row
    }

    fun chip(context: Context, label: String, selected: Boolean, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(if (selected) AndroidColor.WHITE else Theme.TEXT_DIM)
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 5f), Theme.dp(context, 10f), Theme.dp(context, 5f))
            background = rounded(if (selected) Theme.ACCENT_DIM else Theme.SURFACE, Theme.BORDER, 14f, 1f, context)
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun colorSwatch(context: Context, color: Int, onClick: () -> Unit): View =
        View(context).apply {
            background = rounded(color, Theme.BORDER, 6f, 1f, context)
            layoutParams = LinearLayout.LayoutParams(Theme.dp(context, 34f), Theme.dp(context, 24f))
            isClickable = true
            setOnClickListener { onClick() }
        }

    fun spacer(context: Context, heightDp: Float): View =
        View(context).apply { layoutParams = LinearLayout.LayoutParams(1, Theme.dp(context, heightDp)) }

    fun format(value: Float): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        return if (kotlin.math.abs(value - value.toInt()) < 0.0001f) value.toInt().toString()
        else String.format("%.2f", value)
    }

    fun toast(context: Context, message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    fun frame(context: Context, view: View, weight: Float = 1f): FrameLayout =
        FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
            addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
}
