package com.pix2d.editor.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity

import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.pix2d.engine.components.CameraComponent
import com.pix2d.engine.components.Light2D
import com.pix2d.engine.components.ParticleSystem
import com.pix2d.engine.components.SpriteRenderer
import com.pix2d.engine.components.Tilemap
import com.pix2d.engine.ecs.Entity
import com.pix2d.engine.scene.Scene

/**
 * Scene hierarchy: searchable tree of every entity with visibility and lock
 * toggles, matching the Maker look. Supports rename, delete and drag-free
 * reparenting through the inspector.
 */
class HierarchyPanel(context: Context) : LinearLayout(context) {

    var scene: Scene? = null
    var onEntitySelected: ((Entity) -> Unit)? = null
    var onEntityDeleted: ((Entity) -> Unit)? = null
    var onEntityRenamed: ((Entity, String) -> Unit)? = null
    var onEntityVisibilityChanged: ((Entity) -> Unit)? = null
    var onCreateClicked: ((String) -> Unit)? = null
    var onSelectionChanged: ((Int) -> Unit)? = null

    private var selectedId: Int = -1
    private var searchQuery: String = ""
    private val listContainer = LinearLayout(context)
    private val searchField: EditText
    private var filterType: FilterType = FilterType.ALL

    enum class FilterType(val label: String) { ALL("All"), SPRITES("Sprites"), CAMERAS("Cameras"), LIGHTS("Lights"), PARTICLES("FX"), TILES("Tiles") }

    var onFilterChanged: ((FilterType) -> Unit)? = null

    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.SURFACE)

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 8f), Theme.dp(context, 6f), Theme.dp(context, 8f))
            setBackgroundColor(Theme.SURFACE_ALT)
        }
        val title = Theme.text(context, "HIERARCHY", 11f, Theme.TEXT_DIM).apply { letterSpacing = 0.12f }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val addButton = TextView(context).apply {
            text = "+"
            gravity = Gravity.CENTER
            setTextColor(AndroidColor.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = Theme.rounded(Theme.ACCENT, null, 6f, 0f, context)
            layoutParams = LinearLayout.LayoutParams(Theme.dp(context, 26f), Theme.dp(context, 26f))
            setOnClickListener { onCreateClicked?.invoke("GameObject") }
        }
        header.addView(addButton)
        addView(header)

        searchField = EditText(context).apply {
            hint = "Search scene…"
            setHintTextColor(Theme.TEXT_FAINT)
            setTextColor(Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setBackgroundColor(Theme.SURFACE)
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 4f), Theme.dp(context, 10f), Theme.dp(context, 4f))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString() ?: ""
                    rebuild()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        addView(searchField, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 36f)))

        val filterRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(Theme.dp(context, 8f), Theme.dp(context, 4f), Theme.dp(context, 8f), Theme.dp(context, 4f))
        }
        for (filter in FilterType.values()) {
            val chip = Theme.chip(context, filter.label, filter == filterType) {
                filterType = filter
                onFilterChanged?.invoke(filter)
                rebuild()
            }
            val params = LinearLayout.LayoutParams(0, Theme.dp(context, 26f), 1f)
            params.setMargins(Theme.dp(context, 2f), 0, Theme.dp(context, 2f), 0)
            filterRow.addView(chip, params)
        }
        addView(filterRow)
        addView(Theme.divider(context))

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        listContainer.orientation = VERTICAL
        listContainer.setPadding(0, Theme.dp(context, 4f), 0, Theme.dp(context, 24f))
        scroll.addView(listContainer)
        addView(scroll)
    }

    fun setSelectedId(id: Int) {
        selectedId = id
        rebuild()
    }

    fun bindScene(scene: Scene?) {
        this.scene = scene
        rebuild()
    }

    fun rebuild() {
        listContainer.removeAllViews()
        val sc = scene ?: run {
            listContainer.addView(emptyLabel("No scene open"))
            return
        }
        val query = searchQuery.trim().lowercase()
        val roots = sc.world.entities.filter { it.parent == null }
        val matches = if (query.isEmpty()) roots else sc.world.entities.filter { it.name.lowercase().contains(query) }
        val filtered = matches.filter { matchesFilter(it) }
        if (filtered.isEmpty()) {
            listContainer.addView(emptyLabel(if (query.isEmpty()) "Scene is empty.\nTap + to create an object." else "No matches"))
            return
        }
        for (entity in filtered) {
            if (query.isEmpty() && entity.parent == null) {
                addEntityRow(entity, 0)
                addChildren(entity, 1)
            } else {
                addEntityRow(entity, 0)
            }
        }
    }

    private fun matchesFilter(entity: Entity): Boolean = when (filterType) {
        FilterType.ALL -> true
        FilterType.SPRITES -> entity.hasComponent<SpriteRenderer>()
        FilterType.CAMERAS -> entity.hasComponent<CameraComponent>()
        FilterType.LIGHTS -> entity.hasComponent<Light2D>()
        FilterType.PARTICLES -> entity.hasComponent<ParticleSystem>()
        FilterType.TILES -> entity.hasComponent<Tilemap>()
    }

    private fun addChildren(parent: Entity, depth: Int) {
        for (child in parent.children) {
            if (!matchesFilter(child)) continue
            addEntityRow(child, depth)
            addChildren(child, depth + 1)
        }
    }

    private fun addEntityRow(entity: Entity, depth: Int) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 8f + depth * 14f), 0, Theme.dp(context, 6f), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 34f))
            isClickable = true
            setOnClickListener {
                selectedId = entity.id
                onSelectionChanged?.invoke(entity.id)
                onEntitySelected?.invoke(entity)
                rebuild()
            }
            setOnLongClickListener {
                showEntityMenu(entity)
                true
            }
            if (entity.id == selectedId) setBackgroundColor(Theme.ACCENT_DIM) else setBackgroundColor(AndroidColor.TRANSPARENT)
        }

        val icon = TextView(context).apply {
            text = iconFor(entity)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(if (entity.id == selectedId) AndroidColor.WHITE else Theme.TEXT_DIM)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(Theme.dp(context, 20f), Theme.dp(context, 20f))
        }
        row.addView(icon)

        val nameView = TextView(context).apply {
            text = entity.name
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(
                when {
                    !entity.isActive -> Theme.TEXT_FAINT
                    entity.id == selectedId -> AndroidColor.WHITE
                    else -> Theme.TEXT
                }
            )
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(Theme.dp(context, 6f), 0, 0, 0)
        }
        row.addView(nameView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (entity.tag != "Untagged") {
            val tagView = TextView(context).apply {
                text = entity.tag
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                setTextColor(Theme.ACCENT)
                setPadding(Theme.dp(context, 4f), 0, Theme.dp(context, 4f), 0)
            }
            row.addView(tagView)
        }

        val visibility = TextView(context).apply {
            text = if (entity.isActive) "◉" else "○"
            setTextColor(if (entity.isActive) Theme.SUCCESS else Theme.TEXT_FAINT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(Theme.dp(context, 28f), Theme.dp(context, 28f))
            setOnClickListener {
                entity.isActive = !entity.isActive
                onEntityVisibilityChanged?.invoke(entity)
                rebuild()
            }
        }
        row.addView(visibility)
        listContainer.addView(row)
    }

    private fun iconFor(entity: Entity): String = when {
        entity.hasComponent<CameraComponent>() -> "🎥"
        entity.hasComponent<Light2D>() -> "💡"
        entity.hasComponent<ParticleSystem>() -> "✳"
        entity.hasComponent<Tilemap>() -> "▦"
        entity.hasComponent<SpriteRenderer>() -> "🖼"
        else -> "◇"
    }

    private fun emptyLabel(text: String): TextView = Theme.text(context, text, 12f, Theme.TEXT_FAINT).apply {
        gravity = Gravity.CENTER
        setPadding(Theme.dp(context, 12f), Theme.dp(context, 24f), Theme.dp(context, 12f), Theme.dp(context, 24f))
    }

    private fun showEntityMenu(entity: Entity) {
        val popup = android.widget.PopupMenu(context, null)
        popup.menu.add("Rename").setOnMenuItemClickListener {
            promptRename(entity)
            true
        }
        popup.menu.add("Duplicate").setOnMenuItemClickListener {
            scene?.let { sc ->
                val copy = sc.duplicateEntity(entity)
                onEntitySelected?.invoke(copy)
                rebuild()
            }
            true
        }
        popup.menu.add("Delete").setOnMenuItemClickListener {
            onEntityDeleted?.invoke(entity)
            rebuild()
            true
        }
        popup.menu.add(if (entity.isActive) "Deactivate" else "Activate").setOnMenuItemClickListener {
            entity.isActive = !entity.isActive
            rebuild()
            true
        }
        popup.show()
    }

    private fun promptRename(entity: Entity) {
        val input = EditText(context).apply {
            setText(entity.name)
            setTextColor(Theme.TEXT)
            setBackgroundColor(Theme.SURFACE_ALT)
            setPadding(Theme.dp(context, 12f), Theme.dp(context, 8f), Theme.dp(context, 12f), Theme.dp(context, 8f))
        }
        val dialog = android.app.AlertDialog.Builder(context)
            .setTitle("Rename object")
            .setView(input)
            .setPositiveButton("Rename") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty() && newName != entity.name) {
                    onEntityRenamed?.invoke(entity, newName)
                    rebuild()
                }
            }
            .setNegativeButton("Cancel", null)
            .create()
        dialog.show()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        rebuild()
    }
}
