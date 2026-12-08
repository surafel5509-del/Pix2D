package com.pix2d.app

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pix2d.editor.EditorActivity
import com.pix2d.editor.core.EditorHost
import com.pix2d.editor.project.Project
import com.pix2d.editor.ui.EditorLayout
import com.pix2d.engine.project.ProjectStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.io.File

/**
 * Runs the app's own entry points on the JVM.
 *
 * This exists because "Pix2D keeps stopping" happened on the one flow CI never
 * executed: launch the app, create a project, open the Maker. The engine bench
 * covers the project store, but only a real activity lifecycle shows whether the
 * dashboard and the Maker can actually build their UI around it.
 *
 * Robolectric stubs GL, so this is not a rendering test: it asserts the screens
 * construct, the project on disk is complete, and no exception escapes.
 */
@RunWith(AndroidJUnit4::class)
class ProjectFlowTest {

    private val context = ApplicationProvider.getApplicationContext<Pix2DApp>()
    private val created = mutableListOf<File>()
    private var controller: ActivityController<out android.app.Activity>? = null

    @Before
    fun resetEngineState() {
        // The engine is a process-wide singleton; a test must not inherit the
        // failure counters of another.
        com.pix2d.engine.core.Engine.engine?.resetErrorCounters()
    }

    @After
    fun cleanUp() {
        controller?.let { runCatching { it.pause().stop().destroy() } }
        controller = null
        created.forEach { it.deleteRecursively() }
        created.clear()
        com.pix2d.editor.core.CrashGuard.clearLog(context)
    }

    @Test
    fun dashboardStartsWithoutAnError() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller!!.get()
        assertNotNull("dashboard has a content view", activity.window.decorView)
        assertNull("the dashboard did not recover from an error", com.pix2d.editor.core.CrashGuard.lastCrash)
    }

    @Test
    fun creatingProjectFromTheLoaderProducesAnOpenableProject() {
        // This is what the dashboard's "+ New Project" does, via Project.create.
        val project = Project.create(context, "FlowGame", Project.Template.PLATFORMER)
        assertNotNull("project creation returned a project", project)
        project!!
        created.add(project.root)

        // Computed outside the message: a lambda inside a string template does not compile.
        val wrote = project.root.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(project.root).path }.toList()
        assertEquals("creation was not degraded (wrote $wrote)", null, project.lastError)
        assertTrue("settings file written", File(project.root, "ProjectSettings.json").isFile)
        assertTrue("start scene exists", File(project.root, project.settings.startScene).isFile)
        assertTrue(
            "start scene validates",
            ProjectStore.validate(project.root, project.settings.startScene).ok
        )

        // Starting the Maker on it is the step that used to end the process.
        val intent = android.content.Intent(context, EditorActivity::class.java)
            .putExtra(EditorHost.EXTRA_PROJECT_PATH, project.root.absolutePath)
        controller = Robolectric.buildActivity(EditorActivity::class.java, intent).setup()
        val editor = controller!!.get() as EditorActivity

        assertNotNull("the Maker built its editor layout", editor.findEditorLayout())
        assertEquals("the Maker opened the project I created", project.root,
            editor.openProjectOrNull()?.root)
        assertEquals("the Maker opened its start scene",
            project.settings.startScene, editor.currentScenePath())
        assertNull("opening the project did not recover from an error",
            com.pix2d.editor.core.CrashGuard.lastCrash)
    }

    @Test
    fun makerWithoutAProjectShowsTheBrowser() {
        controller = Robolectric.buildActivity(EditorActivity::class.java).setup()
        val editor = controller!!.get() as EditorActivity
        assertTrue(
            "no project resolves to the project browser",
            editor.window.decorView.hasDescendantOfType(com.pix2d.editor.ui.ProjectBrowserView::class.java)
        )
    }

    @Test
    fun openingAMissingProjectFallsBackInsteadOfCrashing() {
        val intent = android.content.Intent(context, EditorActivity::class.java)
            .putExtra(EditorHost.EXTRA_PROJECT_PATH, File(context.cacheDir, "does-not-exist").absolutePath)
        controller = Robolectric.buildActivity(EditorActivity::class.java, intent).setup()
        val editor = controller!!.get() as EditorActivity
        assertTrue(
            "a missing project shows the browser",
            editor.window.decorView.hasDescendantOfType(com.pix2d.editor.ui.ProjectBrowserView::class.java)
        )
    }

    @Test
    fun loopingTheMainThreadKeepsTheAppResponsive() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            "no failure was recorded while the dashboard ran",
            0,
            com.pix2d.engine.core.Engine.engine?.frameErrorCount ?: 0
        )
    }
}

private fun android.view.View.hasDescendantOfType(type: Class<*>): Boolean {
    if (type.isInstance(this)) return true
    if (this is android.view.ViewGroup) {
        for (i in 0 until childCount) if (getChildAt(i).hasDescendantOfType(type)) return true
    }
    return false
}

/** EditorActivity's layout is private; these helpers keep the test honest. */
private fun EditorActivity.findEditorLayout(): EditorLayout? =
    window.decorView.firstDescendantOfType(EditorLayout::class.java)

private fun <T> android.view.View.firstDescendantOfType(type: Class<T>): T? {
    if (type.isInstance(this)) return type.cast(this)
    if (this is android.view.ViewGroup) {
        for (i in 0 until childCount) {
            val found = getChildAt(i).firstDescendantOfType(type)
            if (found != null) return found
        }
    }
    return null
}
