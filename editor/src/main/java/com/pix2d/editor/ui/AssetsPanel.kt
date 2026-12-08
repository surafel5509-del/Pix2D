package com.pix2d.editor.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup

import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.pix2d.editor.project.Project
import com.pix2d.editor.project.ProjectAsset

/**
 * Project browser: scenes, sprites, audio and prefabs in a grid or list, with
 * import, rename, delete and drag-to-scene actions.
 */
class AssetsPanel(context: Context) : LinearLayout(context) {

    var project: Project? = null
    var onAssetClicked: ((ProjectAsset) -> Unit)? = null
    var onAssetDoubleClicked: ((ProjectAsset) -> Unit)? = null
    var onImportSprite: (() -> Unit)? = null
    var onImportAudio: (() -> Unit)? = null
    var onNewScene: (() -> Unit)? = null
    var onAssetDelete: ((ProjectAsset) -> Unit)? = null
    var onAssetRename: ((ProjectAsset, String) -> Unit)? = null
    var onAssetUse: ((ProjectAsset) -> Unit)? = null
    var onNewAnimation: (() -> Unit)? = null

    /** Import one bundled library item into the open project. */
    var onLibraryImport: ((com.pix2d.engine.assets.AssetLibrary.Item) -> Unit)? = null
    var onStatus: ((String) -> Unit)? = null

    private val content = LinearLayout(context)
    private val gridHolder = LinearLayout(context)
    private var selectedPath: String? = null
    private var activeTab: Tab = Tab.ALL
    private var query: String = ""

    enum class Tab(val label: String, val glyph: String) {
        ALL("All", "▦"), SCENES("Scenes", "🎬"), SPRITES("Sprites", "🖼"),
        AUDIO("Audio", "🔊"), PREFABS("Prefabs", "◈")
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.SURFACE)

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 8f), Theme.dp(context, 6f), Theme.dp(context, 8f))
            setBackgroundColor(Theme.SURFACE_ALT)
        }
        val title = Theme.text(context, "PROJECT", 11f, Theme.TEXT_DIM).apply { letterSpacing = 0.12f }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(Theme.text(context, "＋", 17f, AndroidColor.WHITE).apply {
            gravity = Gravity.CENTER
            background = Theme.rounded(Theme.ACCENT, null, 6f, 0f, context)
            layoutParams = LinearLayout.LayoutParams(Theme.dp(context, 26f), Theme.dp(context, 26f))
            setOnClickListener { showImportMenu() }
        })
        addView(header)

        val tabs = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(Theme.dp(context, 6f), Theme.dp(context, 4f), Theme.dp(context, 6f), Theme.dp(context, 4f))
        }
        for (tab in Tab.values()) {
            val chip = Theme.chip(context, tab.label, tab == activeTab) {
                activeTab = tab
                refresh()
            }
            val params = LinearLayout.LayoutParams(0, Theme.dp(context, 28f), 1f)
            params.setMargins(Theme.dp(context, 2f), 0, Theme.dp(context, 2f), 0)
            tabs.addView(chip, params)
        }
        addView(tabs)
        addView(Theme.divider(context))

        val breadcrumb = Theme.text(context, "Assets /", 11f, Theme.TEXT_FAINT).apply {
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 6f), Theme.dp(context, 10f), Theme.dp(context, 6f))
        }
        addView(breadcrumb)

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        content.orientation = VERTICAL
        content.setPadding(0, 0, 0, Theme.dp(context, 24f))
        scroll.addView(content)
        addView(scroll)
    }

    fun bindProject(project: Project?) {
        this.project = project
        refresh()
    }

    fun refresh() {
        content.removeAllViews()
        val proj = project ?: run {
            content.addView(Theme.text(context, "No project open", 12f, Theme.TEXT_FAINT).apply {
                gravity = Gravity.CENTER
                setPadding(0, Theme.dp(context, 32f), 0, 0)
            })
            return
        }

        val assets = when (activeTab) {
            Tab.ALL -> proj.allAssets()
            Tab.SCENES -> proj.sceneFiles()
            Tab.SPRITES -> proj.spriteFiles()
            Tab.AUDIO -> proj.audioFiles()
            Tab.PREFABS -> proj.prefabFiles()
        }.filter { query.isBlank() || it.displayName.lowercase().contains(query.lowercase()) }

        if (assets.isEmpty()) {
            val column = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                setPadding(Theme.dp(context, 16f), Theme.dp(context, 28f), Theme.dp(context, 16f), Theme.dp(context, 16f))
            }
            column.addView(Theme.text(context, "📁", 26f, Theme.TEXT_FAINT).apply { gravity = Gravity.CENTER })
            column.addView(Theme.text(context, "No assets in this folder", 12f, Theme.TEXT_DIM).apply {
                gravity = Gravity.CENTER
                setPadding(0, Theme.dp(context, 6f), 0, Theme.dp(context, 6f))
            })
            column.addView(Theme.actionButton(context, "Import Asset", true, Theme.ACCENT) { showImportMenu() })
            content.addView(column)
            return
        }

        val groups = assets.groupBy { it.type }
        for ((type, items) in groups) {
            val sectionLabel = when (type) {
                ProjectAsset.AssetType.SCENE -> "Scenes"
                ProjectAsset.AssetType.SPRITE -> "Sprites"
                ProjectAsset.AssetType.AUDIO -> "Audio"
                ProjectAsset.AssetType.PREFAB -> "Prefabs"
                ProjectAsset.AssetType.ANIMATION -> "Animations"
                else -> "Other"
            }
            content.addView(Theme.sectionHeader(context, "$sectionLabel  (${items.size})"))
            addAssetGrid(items)
        }
        content.addView(Theme.spacer(context, 8f))
        val footer = Theme.text(context, "${proj.allAssets().size} assets · ${com.pix2d.engine.utils.FileUtils.formatSize(proj.totalSize())}",
            10.5f, Theme.TEXT_FAINT)
        footer.setPadding(Theme.dp(context, 10f), 0, 0, 0)
        content.addView(footer)
    }

    private fun addAssetGrid(items: List<ProjectAsset>) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Theme.dp(context, 6f), Theme.dp(context, 4f), Theme.dp(context, 6f), Theme.dp(context, 4f))
        }
        var count = 0
        for (asset in items) {
            val cell = createAssetCell(asset)
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.setMargins(Theme.dp(context, 3f), 0, Theme.dp(context, 3f), 0)
            row.addView(cell, params)
            count++
            if (count == 3) {
                content.addView(row)
                addAssetGrid(items.drop(items.indexOf(asset) + 1))
                return
            }
        }
        if (count > 0) content.addView(row)
    }

    private fun createAssetCell(asset: ProjectAsset): LinearLayout {
        val selected = asset.relativePath == selectedPath
        val cell = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(Theme.dp(context, 4f), Theme.dp(context, 8f), Theme.dp(context, 4f), Theme.dp(context, 8f))
            background = Theme.rounded(if (selected) Theme.ACCENT_DIM else Theme.SURFACE_ALT,
                if (selected) Theme.ACCENT else Theme.BORDER, 8f, 1f, context)
            isClickable = true
            setOnClickListener {
                selectedPath = asset.relativePath
                onAssetClicked?.invoke(asset)
                refresh()
            }
            setOnLongClickListener {
                showAssetMenu(asset)
                true
            }
        }
        val preview = when (asset.type) {
            ProjectAsset.AssetType.SPRITE -> spritePreview(asset)
            else -> Theme.text(context, glyphFor(asset.type), 22f, Theme.TEXT_DIM).apply { gravity = Gravity.CENTER }
        }
        cell.addView(preview, LinearLayout.LayoutParams(Theme.dp(context, 46f), Theme.dp(context, 46f)))
        cell.addView(Theme.text(context, asset.displayName, 10.5f, Theme.TEXT).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, Theme.dp(context, 6f), 0, 0)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        cell.addView(Theme.text(context, asset.extension.uppercase(), 8.5f, Theme.TEXT_FAINT).apply { gravity = Gravity.CENTER })
        return cell
    }

    private fun spritePreview(asset: ProjectAsset): android.view.View {
        val proj = project ?: return Theme.text(context, "🖼", 22f, Theme.TEXT_DIM)
        val file = java.io.File(proj.root, asset.relativePath)
        return try {
            val options = BitmapFactory.Options().apply { inSampleSize = 2 }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
            if (bitmap != null) {
                ImageView(context).apply {
                    setImageBitmap(bitmap)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    background = Theme.rounded(Theme.BACKGROUND, Theme.BORDER, 4f, 1f, context)
                }
            } else Theme.text(context, "🖼", 22f, Theme.TEXT_DIM).apply { gravity = Gravity.CENTER }
        } catch (e: Exception) {
            Theme.text(context, "🖼", 22f, Theme.TEXT_DIM).apply { gravity = Gravity.CENTER }
        }
    }

    private fun glyphFor(type: ProjectAsset.AssetType): String = when (type) {
        ProjectAsset.AssetType.SCENE -> "🎬"
        ProjectAsset.AssetType.AUDIO -> "🔊"
        ProjectAsset.AssetType.PREFAB -> "◈"
        ProjectAsset.AssetType.ANIMATION -> "▶"
        ProjectAsset.AssetType.SPRITE -> "🖼"
        else -> "📄"
    }

    private fun showAssetMenu(asset: ProjectAsset) {
        val popup = android.widget.PopupMenu(context, null)
        when (asset.type) {
            ProjectAsset.AssetType.PREFAB -> popup.menu.add("Add to Scene")
                .setOnMenuItemClickListener { onAssetUse?.invoke(asset); true }
            ProjectAsset.AssetType.ANIMATION -> popup.menu.add("Assign to Selection")
                .setOnMenuItemClickListener { onAssetUse?.invoke(asset); true }
            ProjectAsset.AssetType.SPRITE -> popup.menu.add("Assign to Selection")
                .setOnMenuItemClickListener { onAssetUse?.invoke(asset); true }
            else -> popup.menu.add("Open")
                .setOnMenuItemClickListener { onAssetDoubleClicked?.invoke(asset); true }
        }
        popup.menu.add("Rename").setOnMenuItemClickListener { promptRename(asset); true }
        popup.menu.add("Delete").setOnMenuItemClickListener { onAssetDelete?.invoke(asset); true }
        popup.show()
    }

    private fun promptRename(asset: ProjectAsset) {
        val input = android.widget.EditText(context).apply {
            setText(asset.displayName)
            setTextColor(Theme.TEXT)
            setBackgroundColor(Theme.SURFACE_ALT)
            setPadding(Theme.dp(context, 12f), Theme.dp(context, 8f), Theme.dp(context, 12f), Theme.dp(context, 8f))
        }
        android.app.AlertDialog.Builder(context)
            .setTitle("Rename asset")
            .setView(input)
            .setPositiveButton("Rename") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) onAssetRename?.invoke(asset, newName)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showImportMenu() {
        val options = arrayOf(
            "New Scene", "Import Sprite (PNG)", "Import Audio (WAV)", "New Animation Clip",
            "Browse Starter Library"
        )
        android.app.AlertDialog.Builder(context)
            .setTitle("Create / Import")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> onNewScene?.invoke()
                    1 -> onImportSprite?.invoke()
                    2 -> onImportAudio?.invoke()
                    3 -> onNewAnimation?.invoke()
                    4 -> showLibraryBrowser()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Browses the art and sound bundled with Pix2D and imports the chosen item
     * into this project, so a new game never starts completely empty.
     */
    private fun showLibraryBrowser() {
        val library = com.pix2d.engine.assets.AssetLibrary
        val entries = library.items
        val labels = entries.map { item ->
            val size = if (item.category == com.pix2d.engine.assets.AssetLibrary.Item.Category.SPRITE)
                "  (${item.pixelWidth}x${item.pixelHeight})" else ""
            "${item.category.label}  ·  ${item.displayName}$size"
        }.toTypedArray()
        android.app.AlertDialog.Builder(context)
            .setTitle("Starter Library")
            .setItems(labels) { _, which ->
                onLibraryImport?.invoke(entries[which])
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun setQuery(q: String) {
        query = q
        refresh()
    }
}
