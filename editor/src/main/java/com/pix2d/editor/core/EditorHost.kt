package com.pix2d.editor.core

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.pix2d.editor.EditorActivity

/** Helpers the app module uses to launch the Maker and the Player. */
object EditorHost {
    const val EXTRA_PROJECT_PATH = "pix2d.project_path"
    const val EXTRA_SCENE_PATH = "pix2d.scene_path"
    const val EXTRA_PLAY_IMMEDIATELY = "pix2d.play_immediately"

    fun launchEditor(context: Context, projectPath: String? = null) {
        val intent = Intent(context, EditorActivity::class.java)
        if (projectPath != null) intent.putExtra(EXTRA_PROJECT_PATH, projectPath)
        context.startActivity(intent)
    }

    fun launchPlayer(context: Context, projectPath: String, scenePath: String? = null) {
        val intent = Intent(context, EditorActivity::class.java)
        intent.putExtra(EXTRA_PROJECT_PATH, projectPath)
        if (scenePath != null) intent.putExtra(EXTRA_SCENE_PATH, scenePath)
        intent.putExtra(EXTRA_PLAY_IMMEDIATELY, true)
        context.startActivity(intent)
    }

    fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun openExternal(context: Context, uri: Uri) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }

    fun finishWithResult(activity: Activity, resultCode: Int = Activity.RESULT_OK) {
        activity.setResult(resultCode)
        activity.finish()
    }
}
