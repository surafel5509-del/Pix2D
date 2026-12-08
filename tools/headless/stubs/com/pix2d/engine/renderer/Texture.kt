package com.pix2d.engine.renderer

/**
 * Headless texture descriptor (tools/headless only). The real engine class owns
 * a GL handle; off-device we only need the metadata scene/prefab code touches.
 */
class Texture(
    var width: Int = 1,
    var height: Int = 1,
    var path: String = ""
) {
    var handle: Int = 0
    var filterNearest: Boolean = true
    override fun toString(): String = "Texture($path ${width}x$height)"
}
