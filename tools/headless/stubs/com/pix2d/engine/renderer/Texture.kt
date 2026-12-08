package com.pix2d.engine.renderer

/**
 * Headless texture descriptor (tools/headless only). The real engine class owns
 * a GL handle; off-device we only need the metadata scene/prefab code touches.
 */
class Texture(val width: Int = 1, val height: Int = 1) {
    var name: String = ""
    var textureId: Int = 0
    var isPremultiplied: Boolean = false
    enum class FilterMode { NEAREST, LINEAR }
    enum class WrapMode { CLAMP, REPEAT, MIRRORED }
    var filterMode: FilterMode = FilterMode.NEAREST
    var wrapMode: WrapMode = WrapMode.CLAMP
    override fun toString(): String = "Texture($name ${width}x$height)"
}
