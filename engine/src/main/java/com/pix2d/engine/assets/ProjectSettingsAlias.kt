package com.pix2d.engine.assets

/**
 * Project settings live in [com.pix2d.engine.project.ProjectSettings] so the
 * platform-free parts of the engine (and the headless bench) can read them.
 * The alias keeps the asset-layer import path stable for existing callers.
 */
typealias ProjectSettings = com.pix2d.engine.project.ProjectSettings
