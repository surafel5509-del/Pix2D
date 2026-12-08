package com.pix2d.editor.ui

import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.pix2d.editor.project.Project
import com.pix2d.engine.utils.FileUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Start screen of the Maker: recent projects, create new project from a
 * template, open a project folder. This is the first thing a user sees.
 */
class ProjectBrowserView(context: Context) : LinearLayout(context) {

    var onProjectOpened: ((Project) -> Unit)? = null
    var onProjectCreated: ((Project) -> Unit)? = null

    private val projectList = LinearLayout(context)

    init {
        orientation = VERTICAL
        setBackgroundColor(Theme.BACKGROUND)

        val hero = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(Theme.dp(context, 20f), Theme.dp(context, 24f), Theme.dp(context, 20f), Theme.dp(context, 16f))
            setBackgroundColor(Theme.SURFACE)
        }
        val brandRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brandRow.addView(Theme.text(context, "PIX", 26f, AndroidColor.WHITE).apply {
            setTypeface(typeface, android.graphics.Typeface.BOLD); letterSpacing = 0.05f
        })
        brandRow.addView(Theme.text(context, "2D", 26f, Theme.ACCENT).apply {
            setTypeface(typeface, android.graphics.Typeface.BOLD); letterSpacing = 0.05f
        })
        brandRow.addView(Theme.text(context, "  MAKER", 12f, Theme.TEXT_DIM).apply {
            letterSpacing = 0.3f
            setPadding(Theme.dp(context, 6f), Theme.dp(context, 10f), 0, 0)
        })
        hero.addView(brandRow)
        hero.addView(Theme.text(context, "The 2D game engine built for Android", 13f, Theme.TEXT_DIM).apply {
            setPadding(0, Theme.dp(context, 6f), 0, Theme.dp(context, 4f))
        })
        hero.addView(Theme.text(context, "Engine ${com.pix2d.engine.core.BuildInfo.VERSION} · OpenGL ES 3.0 · Kotlin", 10.5f, Theme.TEXT_FAINT))
        addView(hero)

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(Theme.dp(context, 16f), Theme.dp(context, 14f), Theme.dp(context, 16f), Theme.dp(context, 6f))
        }
        actions.addView(Theme.actionButton(context, "＋  New Project", true, Theme.ACCENT) { showNewProjectDialog() },
            LinearLayout.LayoutParams(0, Theme.dp(context, 44f), 1f).apply { setMargins(0, 0, Theme.dp(context, 8f), 0) })
        actions.addView(Theme.actionButton(context, "Open Folder", false) { showOpenDialog() },
            LinearLayout.LayoutParams(0, Theme.dp(context, 44f), 1f))
        addView(actions)

        val sectionLabel = Theme.text(context, "RECENT PROJECTS", 11f, Theme.TEXT_DIM).apply {
            letterSpacing = 0.12f
            setPadding(Theme.dp(context, 18f), Theme.dp(context, 16f), 0, Theme.dp(context, 8f))
        }
        addView(sectionLabel)

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        projectList.orientation = VERTICAL
        projectList.setPadding(Theme.dp(context, 10f), 0, Theme.dp(context, 10f), Theme.dp(context, 20f))
        scroll.addView(projectList)
        addView(scroll)

        val footer = Theme.text(context, "All projects are stored on this device in Android/data/com.pix2d.app/files/Projects",
            9.5f, Theme.TEXT_FAINT).apply {
            setPadding(Theme.dp(context, 16f), Theme.dp(context, 10f), Theme.dp(context, 16f), Theme.dp(context, 14f))
        }
        addView(footer)

        refresh()
    }

    fun refresh() {
        projectList.removeAllViews()
        val projects = Project.listProjects(context)
        if (projects.isEmpty()) {
            val empty = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                setPadding(Theme.dp(context, 20f), Theme.dp(context, 36f), Theme.dp(context, 20f), Theme.dp(context, 20f))
                setBackgroundColor(Theme.SURFACE)
            }
            empty.addView(Theme.text(context, "🎮", 34f, Theme.TEXT_FAINT))
            empty.addView(Theme.text(context, "No projects yet", 15f, Theme.TEXT).apply {
                setPadding(0, Theme.dp(context, 10f), 0, Theme.dp(context, 4f))
            })
            empty.addView(Theme.text(context, "Create your first game with a template,\nor start from an empty scene.", 12f, Theme.TEXT_DIM).apply {
                gravity = Gravity.CENTER
            })
            empty.addView(Theme.actionButton(context, "Create Project", true, Theme.ACCENT) { showNewProjectDialog() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Theme.dp(context, 40f)).apply {
                    topMargin = Theme.dp(context, 16f)
                })
            projectList.addView(empty, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return
        }
        for (file in projects) {
            projectList.addView(projectCard(file))
        }
    }

    private fun projectCard(file: File): LinearLayout {
        val settings = com.pix2d.engine.assets.ProjectSettings()
        settings.load(File(file, "ProjectSettings.json"))
        val card = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(context, 14f), Theme.dp(context, 12f), Theme.dp(context, 14f), Theme.dp(context, 12f))
            background = Theme.rounded(Theme.SURFACE, Theme.BORDER, 10f, 1f, context)
            isClickable = true
            setOnClickListener { Project.open(file)?.let { proj -> onProjectOpened?.invoke(proj) } }
            setOnLongClickListener { showCardMenu(file); true }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = Theme.dp(context, 8f) }
        }
        val icon = TextView(context).apply {
            text = "🎮"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(Theme.dp(context, 46f), Theme.dp(context, 46f))
            background = Theme.rounded(Theme.SURFACE_HIGH, Theme.BORDER, 10f, 1f, context)
        }
        card.addView(icon)
        val info = LinearLayout(context).apply { orientation = VERTICAL }
        info.addView(Theme.text(context, settings.projectName, 14f, Theme.TEXT))
        val date = SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.US).format(Date(file.lastModified()))
        info.addView(Theme.text(context, date, 10.5f, Theme.TEXT_FAINT).apply {
            setPadding(0, Theme.dp(context, 3f), 0, 0)
        })
        val sceneCount = File(file, "Scenes").listFiles { f -> f.extension == "scene" }?.size ?: 0
        info.addView(Theme.text(context, "$sceneCount scenes · v${settings.version}", 10f, Theme.TEXT_DIM).apply {
            setPadding(0, Theme.dp(context, 2f), 0, 0)
        })
        card.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(Theme.dp(context, 12f), 0, 0, 0)
        })
        card.addView(Theme.text(context, "›", 20f, Theme.TEXT_FAINT))
        return card
    }

    private fun showCardMenu(file: File) {
        val options = arrayOf("Open", "Duplicate", "Delete")
        android.app.AlertDialog.Builder(context)
            .setTitle(file.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> Project.open(file)?.let { onProjectOpened?.invoke(it) }
                    1 -> {
                        val copy = Project.duplicate(context, file.name, file)
                        if (copy != null) Theme.toast(context, "Duplicated to ${copy.name}")
                        else Theme.toast(context, "Could not duplicate the project")
                        refresh()
                    }
                    2 -> {
                        android.app.AlertDialog.Builder(context)
                            .setTitle("Delete project?")
                            .setMessage("This permanently deletes ${file.name}")
                            .setPositiveButton("Delete") { _, _ ->
                                FileUtils.deleteRecursive(file)
                                refresh()
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                }
            }
            .show()
    }

    private fun showNewProjectDialog() {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Theme.dp(context, 16f), Theme.dp(context, 12f), Theme.dp(context, 16f), Theme.dp(context, 8f))
        }
        val nameField = EditText(context).apply {
            hint = "My Game"
            setHintTextColor(Theme.TEXT_FAINT)
            setTextColor(Theme.TEXT)
            setPadding(Theme.dp(context, 10f), Theme.dp(context, 8f), Theme.dp(context, 10f), Theme.dp(context, 8f))
            background = Theme.rounded(Theme.SURFACE, Theme.BORDER, 6f, 1f, context)
        }
        container.addView(Theme.text(context, "Project name", 11f, Theme.TEXT_DIM))
        container.addView(nameField, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = Theme.dp(context, 4f); bottomMargin = Theme.dp(context, 14f)
        })
        container.addView(Theme.text(context, "Template", 11f, Theme.TEXT_DIM))
        var selectedTemplate = Project.Template.PLATFORMER
        val chips = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Theme.dp(context, 6f), 0, 0)
        }
        for (template in Project.Template.values()) {
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Theme.dp(context, 10f), Theme.dp(context, 10f), Theme.dp(context, 10f), Theme.dp(context, 10f))
                background = Theme.rounded(if (template == selectedTemplate) Theme.ACCENT_DIM else Theme.SURFACE,
                    if (template == selectedTemplate) Theme.ACCENT else Theme.BORDER, 8f, 1f, context)
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = Theme.dp(context, 6f) }
            }
            val textColumn = LinearLayout(context).apply { orientation = VERTICAL }
            textColumn.addView(Theme.text(context, template.label, 13f, AndroidColor.WHITE))
            textColumn.addView(Theme.text(context, template.description, 10.5f, Theme.TEXT_DIM))
            row.addView(textColumn)
            row.setOnClickListener {
                selectedTemplate = template
                for (i in 0 until chips.childCount) {
                    val child = chips.getChildAt(i) as LinearLayout
                    val t = Project.Template.values()[i]
                    child.background = Theme.rounded(if (t == selectedTemplate) Theme.ACCENT_DIM else Theme.SURFACE,
                        if (t == selectedTemplate) Theme.ACCENT else Theme.BORDER, 8f, 1f, context)
                }
            }
            chips.addView(row)
        }
        container.addView(chips)
        val scroll = ScrollView(context).apply { addView(container) }

        android.app.AlertDialog.Builder(context)
            .setTitle("New Project")
            .setView(scroll)
            .setPositiveButton("Create") { _, _ ->
                val name = nameField.text.toString().trim().ifBlank { "New Game" }
                val proj = Project.create(context, name, selectedTemplate)
                if (proj == null) {
                    Theme.toast(context, "Could not create the project. Check free storage.")
                } else {
                    proj.lastError?.let { reason ->
                        // The project exists and opens; tell the user what degraded.
                        Theme.toast(context, "Project created, but: $reason")
                    }
                    onProjectCreated?.invoke(proj)
                }
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showOpenDialog() {
        val projects = Project.listProjects(context)
        if (projects.isEmpty()) {
            Theme.toast(context, "No projects found on this device")
            return
        }
        val names = projects.map { it.name }.toTypedArray()
        android.app.AlertDialog.Builder(context)
            .setTitle("Open Project")
            .setItems(names) { _, which ->
                Project.open(projects[which])?.let { proj -> onProjectOpened?.invoke(proj) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refresh()
    }
}
