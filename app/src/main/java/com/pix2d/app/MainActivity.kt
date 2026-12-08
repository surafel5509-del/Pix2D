package com.pix2d.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.pix2d.editor.EditorActivity
import com.pix2d.editor.core.EditorHost
import com.pix2d.editor.project.Project
import com.pix2d.editor.ui.Theme
import com.pix2d.engine.assets.ProjectSettings
import com.pix2d.engine.core.BuildInfo
import com.pix2d.engine.utils.FileUtils
import java.io.File

/**
 * Pix2D launcher: pick up a project, jump into the Maker, or run a game
 * fullscreen in the player. The launcher is a real dashboard, not a demo screen.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.BACKGROUND
        window.navigationBarColor = Theme.BACKGROUND
        showDashboard()
    }

    private fun showDashboard() {
        val scroll = ScrollView(this).apply { setBackgroundColor(Theme.BACKGROUND) }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, Theme.dp(this@MainActivity, 32f))
        }
        scroll.addView(content)
        setContentView(scroll)

        content.addView(buildHeader())
        content.addView(buildPrimaryActions())

        val projects = Project.listProjects(this)
        val label = TextView(this).apply {
            text = "YOUR PROJECTS"
            setTextColor(Theme.TEXT_DIM)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            letterSpacing = 0.12f
            setPadding(Theme.dp(this@MainActivity, 18f), Theme.dp(this@MainActivity, 18f), 0, Theme.dp(this@MainActivity, 8f))
        }
        content.addView(label)

        if (projects.isEmpty()) content.addView(buildEmptyState())
        else projects.forEach { content.addView(buildProjectRow(it)) }

        content.addView(buildFooter())
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Theme.dp(this@MainActivity, 20f), Theme.dp(this@MainActivity, 28f),
                Theme.dp(this@MainActivity, 20f), Theme.dp(this@MainActivity, 20f))
            setBackgroundColor(Theme.SURFACE)
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        brand.addView(TextView(this).apply {
            text = "PIX"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            letterSpacing = 0.06f
        })
        brand.addView(TextView(this).apply {
            text = "2D"
            setTextColor(Theme.ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            letterSpacing = 0.06f
        })
        header.addView(brand)
        header.addView(TextView(this).apply {
            text = "Professional 2D game engine & maker for Android"
            setTextColor(Theme.TEXT_DIM)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, Theme.dp(this@MainActivity, 8f), 0, Theme.dp(this@MainActivity, 4f))
        })
        header.addView(TextView(this).apply {
            text = "Kotlin · OpenGL ES 3.0 · ${com.pix2d.engine.core.BuildInfo.CODENAME} ${BuildInfo.VERSION}"
            setTextColor(Theme.TEXT_FAINT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        })
        return header
    }

    private fun buildPrimaryActions(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Theme.dp(this@MainActivity, 16f), Theme.dp(this@MainActivity, 16f),
                Theme.dp(this@MainActivity, 16f), 0)
        }

        val newProject = actionCard(
            "＋", "New Project", "Create a game from a template or blank scene", Theme.ACCENT
        ) {
            val name = "MyGame_" + FileUtils.timestamp().takeLast(5)
            val project = Project.create(this, name, Project.Template.PLATFORMER)
            if (project != null) openEditor(project)
            else Theme.toast(this, "Could not create project")
        }
        column.addView(newProject)

        val openMaker = actionCard(
            "⌘", "Open Maker", "Continue editing your latest project", Theme.SURFACE_HIGH
        ) {
            val latest = Project.listProjects(this).firstOrNull()
            if (latest != null) {
                val project = Project.open(latest)
                if (project != null) openEditor(project)
            } else Theme.toast(this, "No project yet — create one first")
        }
        column.addView(openMaker)

        val browse = actionCard(
            "◈", "Engine Features", "Explore everything Pix2D ships with", Theme.SURFACE_HIGH
        ) { showFeatures() }
        column.addView(browse)
        return column
    }

    private fun actionCard(glyph: String, title: String, subtitle: String, accent: Int, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(this@MainActivity, 14f), Theme.dp(this@MainActivity, 14f),
                Theme.dp(this@MainActivity, 14f), Theme.dp(this@MainActivity, 14f))
            background = Theme.rounded(Theme.SURFACE_ALT, Theme.BORDER, 12f, 1f, this@MainActivity)
            isClickable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = Theme.dp(this@MainActivity, 10f) }
        }
        row.addView(TextView(this).apply {
            text = glyph
            gravity = Gravity.CENTER
            setTextColor(if (accent == Theme.SURFACE_HIGH) Theme.TEXT else Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            background = Theme.rounded(
                if (accent == Theme.SURFACE_HIGH) Theme.SURFACE_HIGH else accent,
                Theme.BORDER, 10f, 1f, this@MainActivity
            )
            layoutParams = LinearLayout.LayoutParams(Theme.dp(this@MainActivity, 50f), Theme.dp(this@MainActivity, 50f))
        })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = title
            setTextColor(Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        })
        texts.addView(TextView(this).apply {
            text = subtitle
            setTextColor(Theme.TEXT_DIM)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, Theme.dp(this@MainActivity, 3f), 0, 0)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(Theme.dp(this@MainActivity, 14f), 0, 0, 0)
        })
        row.addView(TextView(this).apply {
            text = "›"
            setTextColor(Theme.TEXT_FAINT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        })
        return row
    }

    private fun buildEmptyState(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(Theme.dp(this@MainActivity, 24f), Theme.dp(this@MainActivity, 30f),
                Theme.dp(this@MainActivity, 24f), Theme.dp(this@MainActivity, 24f))
            background = Theme.rounded(Theme.SURFACE, Theme.BORDER, 12f, 1f, this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(Theme.dp(this@MainActivity, 16f), 0, Theme.dp(this@MainActivity, 16f), 0)
            }
        }
        column.addView(TextView(this).apply {
            text = "🎮"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
        })
        column.addView(TextView(this).apply {
            text = "No projects yet"
            setTextColor(Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, Theme.dp(this@MainActivity, 8f), 0, 0)
        })
        return column
    }

    private fun buildProjectRow(file: File): View {
        val settings = ProjectSettings()
        settings.load(File(file, "ProjectSettings.json"))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Theme.dp(this@MainActivity, 14f), Theme.dp(this@MainActivity, 12f),
                Theme.dp(this@MainActivity, 12f), Theme.dp(this@MainActivity, 12f))
            background = Theme.rounded(Theme.SURFACE, Theme.BORDER, 10f, 1f, this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(Theme.dp(this@MainActivity, 16f), 0, Theme.dp(this@MainActivity, 16f), Theme.dp(this@MainActivity, 8f))
            }
            setOnClickListener { Project.open(file)?.let { openEditor(it) } }
        }
        row.addView(TextView(this).apply {
            text = "🎮"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(Theme.dp(this@MainActivity, 42f), Theme.dp(this@MainActivity, 42f))
        })
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        info.addView(TextView(this).apply {
            text = settings.projectName
            setTextColor(Theme.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        })
        info.addView(TextView(this).apply {
            text = "Edit in Maker · v${settings.version}"
            setTextColor(Theme.TEXT_FAINT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(0, Theme.dp(this@MainActivity, 2f), 0, 0)
        })
        row.addView(info, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(Theme.dp(this@MainActivity, 12f), 0, 0, 0)
        })
        val playButton = TextView(this).apply {
            text = "▶ Run"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            setPadding(Theme.dp(this@MainActivity, 12f), Theme.dp(this@MainActivity, 6f),
                Theme.dp(this@MainActivity, 12f), Theme.dp(this@MainActivity, 6f))
            background = Theme.rounded(Theme.PLAY, null, 8f, 0f, this@MainActivity)
            setOnClickListener {
                val intent = Intent(this@MainActivity, PlayerActivity::class.java)
                intent.putExtra(PlayerActivity.EXTRA_PROJECT_PATH, file.absolutePath)
                startActivity(intent)
            }
        }
        row.addView(playButton)
        return row
    }

    private fun buildFooter(): View {
        val footer = TextView(this).apply {
            text = "Pix2D ships the engine (renderer, physics, audio, ECS, scripting), " +
                "the Maker editor (hierarchy, inspector, assets, gizmos, undo) and a fullscreen player."
            setTextColor(Theme.TEXT_FAINT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setPadding(Theme.dp(this@MainActivity, 18f), Theme.dp(this@MainActivity, 22f),
                Theme.dp(this@MainActivity, 18f), 0)
        }
        return footer
    }

    private fun showFeatures() {
        val features = listOf(
            "Renderer" to "OpenGL ES 3.0 sprite batching, shapes, particles, world text, camera, post FX",
            "Physics" to "Rigidbody 2D, box/circle/polygon colliders, triggers, raycasts, overlaps",
            "Scenes" to "Entity component scenes, JSON project format, prefab duplicating, layers and tags",
            "Scripting" to "Gameplay scripts with lifecycle, collisions, input, timers and tweens",
            "Maker" to "Scene view, hierarchy, inspector, project browser, gizmos, snapping, undo/redo",
            "Audio" to "SoundPool SFX, streaming music, procedural tone/noise generation",
            "Player" to "Fullscreen run mode with virtual gamepad controls",
            "Export" to "Copy the full project folder for sharing or backup"
        )
        val message = features.joinToString("\n\n") { (title, description) -> "▸ $title\n   $description" }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Pix2D ${BuildInfo.VERSION} — Engine Features")
            .setMessage(message)
            .setPositiveButton("Open Maker") { _, _ ->
                val latest = Project.listProjects(this).firstOrNull()
                if (latest != null) Project.open(latest)?.let { openEditor(it) }
                else Theme.toast(this, "Create a project first")
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openEditor(project: Project) {
        val intent = Intent(this, EditorActivity::class.java)
        intent.putExtra(EditorHost.EXTRA_PROJECT_PATH, project.root.absolutePath)
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        showDashboard()
    }
}
