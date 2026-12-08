package com.pix2d.editor.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.pix2d.engine.core.Engine
import com.pix2d.editor.gizmo.Gizmo

/**
 * Full programmatic Maker layout:
 *
 *  ┌─────────────────────────────────────────┐
 *  │ Toolbar                                 │
 *  ├──────────────────────────┬──────────────┤
 *  │ Viewport                 │  Side panel  │
 *  │ (GL scene view)          │  Hierarchy   │
 *  │                          │  Assets      │
 *  │                          │  Inspector   │
 *  ├──────────────────────────┤              │
 *  │ Status / console bar     │              │
 *  └──────────────────────────┴──────────────┘
 *
 * The side panel collapses on compact portrait phones and can be opened from
 * the toolbar, so the editor works on every Android form factor.
 */
class EditorLayout(context: Context, val engine: Engine) : LinearLayout(context) {

    val toolbar: ToolbarView
    val viewport: EditorViewport
    val hierarchy: HierarchyPanel
    val assets: AssetsPanel
    val inspector: InspectorPanel
    val statusBar: StatusBarView
    val console: ConsoleView
    val gizmo: Gizmo = Gizmo()

    private val sidePanel: LinearLayout
    private val sideTabs: LinearLayout
    private val sideContent: FrameLayout
    private val viewportContainer: FrameLayout
    private val modePill: TextView
    private val zoomBadge: TextView

    var onPanelTabSelected: ((PanelTab) -> Unit)? = null
    var activeTab: PanelTab = PanelTab.HIERARCHY
        private set

    enum class PanelTab(val label: String, val glyph: String) {
        HIERARCHY("Hierarchy", "☰"),
        ASSETS("Assets", "▦"),
        INSPECTOR("Inspector", "◈"),
        CONSOLE("Console", "❯")
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.BACKGROUND)

        toolbar = ToolbarView(context)
        addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 50f)))

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val viewportColumn = LinearLayout(context).apply { orientation = VERTICAL }
        viewportContainer = FrameLayout(context)
        viewport = EditorViewport(context, engine)
        viewportContainer.addView(viewport, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        viewport.gizmo = gizmo

        modePill = TextView(context).apply {
            text = "Select"
            setTextColor(Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 5f), Theme.dp(context, 10f), Theme.dp(context, 5f))
            background = Theme.rounded(Theme.SURFACE_HIGH, Theme.BORDER, 12f, 1f, context)
            alpha = 0.95f
        }
        viewportContainer.addView(modePill, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START
        ).apply { setMargins(Theme.dp(context, 10f), Theme.dp(context, 10f), 0, 0) })

        zoomBadge = TextView(context).apply {
            text = "1:1"
            setTextColor(Theme.TEXT_FAINT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setPadding(Theme.dp(context, 8f), Theme.dp(context, 4f), Theme.dp(context, 8f), Theme.dp(context, 4f))
            background = Theme.rounded(Theme.SURFACE_HIGH, Theme.BORDER, 10f, 1f, context)
            alpha = 0.9f
            setOnClickListener {
                engine.frameAll()
                viewport.refresh()
                updateZoomBadge()
            }
        }
        viewportContainer.addView(zoomBadge, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END
        ).apply { setMargins(0, Theme.dp(context, 10f), Theme.dp(context, 10f), 0) })

        val zoomControls = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(floatingButton("＋") { engine.zoomEditorCamera(1.25f); viewport.refresh(); updateZoomBadge() })
            addView(floatingButton("−") { engine.zoomEditorCamera(0.8f); viewport.refresh(); updateZoomBadge() })
            addView(floatingButton("≡") { showPanelTab(PanelTab.HIERARCHY) })
        }
        viewportContainer.addView(zoomControls, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.BOTTOM
        ).apply { setMargins(0, 0, Theme.dp(context, 10f), Theme.dp(context, 10f)) })

        viewportColumn.addView(viewportContainer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        statusBar = StatusBarView(context)
        viewportColumn.addView(statusBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(context, 26f)))
        body.addView(viewportColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

        sidePanel = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(Theme.SURFACE)
        }
        sideTabs = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setBackgroundColor(Theme.SURFACE_ALT)
            setPadding(Theme.dp(context, 4f), Theme.dp(context, 4f), Theme.dp(context, 4f), 0)
        }
        for (tab in PanelTab.values()) {
            sideTabs.addView(tabButton(tab), LinearLayout.LayoutParams(0, Theme.dp(context, 34f), 1f))
        }
        sidePanel.addView(sideTabs)
        sideContent = FrameLayout(context)
        sidePanel.addView(sideContent, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        hierarchy = HierarchyPanel(context)
        assets = AssetsPanel(context)
        inspector = InspectorPanel(context)
        console = ConsoleView(context)
        console.onClose = { showPanelTab(PanelTab.HIERARCHY) }
        statusBar.onConsoleToggle = {
            val showing = console.parent != null
            if (showing) showPanelTab(PanelTab.HIERARCHY) else showPanelTab(PanelTab.CONSOLE)
            statusBar.highlightConsole(!showing)
        }
        showPanelTab(PanelTab.HIERARCHY)

        val sideWidth = if (isTablet()) Theme.dp(context, 340f) else Theme.dp(context, 270f)
        body.addView(sidePanel, LinearLayout.LayoutParams(sideWidth, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(body)

        sidePanel.visibility = if (isCompactPortrait()) View.GONE else View.VISIBLE
    }

    private fun isTablet(): Boolean {
        val metrics = context.resources.displayMetrics
        return minOf(metrics.widthPixels, metrics.heightPixels) / metrics.density >= 600f
    }

    private fun isCompactPortrait(): Boolean {
        val metrics = context.resources.displayMetrics
        return metrics.heightPixels > metrics.widthPixels * 1.5f
    }

    fun isSidePanelVisible(): Boolean = sidePanel.visibility == View.VISIBLE

    fun toggleSidePanel() {
        sidePanel.visibility = if (sidePanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    fun showSidePanel() { sidePanel.visibility = View.VISIBLE }

    fun showPanelTab(tab: PanelTab) {
        activeTab = tab
        sideContent.removeAllViews()
        val view: View = when (tab) {
            PanelTab.HIERARCHY -> hierarchy
            PanelTab.ASSETS -> assets
            PanelTab.INSPECTOR -> inspector
            PanelTab.CONSOLE -> console
        }
        (view.parent as? ViewGroup)?.removeView(view)
        sideContent.addView(view, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        highlightTabs()
        onPanelTabSelected?.invoke(tab)
        showSidePanel()
    }

    private fun highlightTabs() {
        for (i in 0 until sideTabs.childCount) {
            val view = sideTabs.getChildAt(i) as? TextView ?: continue
            val tab = PanelTab.values()[i]
            val selected = tab == activeTab
            view.setTextColor(if (selected) AndroidColor.WHITE else Theme.TEXT_DIM)
            view.background = Theme.rounded(if (selected) Theme.SURFACE_HIGH else AndroidColor.TRANSPARENT,
                if (selected) Theme.ACCENT else null, 7f, 1f, context)
        }
    }

    private fun tabButton(tab: PanelTab): TextView = TextView(context).apply {
        text = "${tab.glyph}  ${tab.label}"
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        setTextColor(Theme.TEXT_DIM)
        setPadding(Theme.dp(context, 4f), 0, Theme.dp(context, 4f), 0)
        isClickable = true
        setOnClickListener { showPanelTab(tab) }
    }

    private fun floatingButton(glyph: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = glyph
        gravity = Gravity.CENTER
        setTextColor(Theme.TEXT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        background = Theme.rounded(Theme.SURFACE_HIGH, Theme.BORDER, 8f, 1f, context)
        layoutParams = LinearLayout.LayoutParams(Theme.dp(context, 36f), Theme.dp(context, 36f)).apply {
            setMargins(0, 0, 0, Theme.dp(context, 6f))
        }
        isClickable = true
        setOnClickListener { onClick() }
    }

    fun setModePill(text: String) { modePill.text = text }

    /** Refreshes the live counters shown at the bottom right of the viewport. */
    fun updateStatusCounters() {
        val scene = engine.scene
        val total = scene?.world?.entities?.size ?: 0
        statusBar.setCounters(total, if (engine.selectedEntityId > 0) 1 else 0, engine.getFps().toInt())
    }

    fun updateZoomBadge() {
        val size = engine.getEditorCameraSize()
        val zoomPercent = (6f / size.coerceAtLeast(0.001f) * 100f)
        zoomBadge.text = "⤢ ${zoomPercent.toInt()}%"
    }

    fun setStatus(text: String) = statusBar.setStatus(text)
    fun log(message: String) = console.append(message)
    fun refreshHierarchy() = hierarchy.rebuild()
    fun refreshInspector() = inspector.refresh()
    fun refreshAssets() = assets.refresh()
}
