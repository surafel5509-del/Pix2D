package com.pix2d.app

import android.app.Application
import com.pix2d.editor.core.CrashGuard
import com.pix2d.engine.utils.Logger

/**
 * Process entry point. Installs [CrashGuard] before any activity is created so
 * a failure anywhere in the engine or the Maker is logged and recovered from
 * instead of showing "Pix2D keeps stopping".
 */
class Pix2DApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        Logger.i("Pix2D ${com.pix2d.engine.core.BuildInfo.VERSION} starting")
    }
}
