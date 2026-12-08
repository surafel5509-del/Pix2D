package android.content

/**
 * Headless stand-in for the two Context members the platform-free engine file
 * utilities use (tools/headless only). Device builds link the real framework.
 */
abstract class Context {
    abstract val filesDir: java.io.File
    open fun getExternalFilesDir(type: String?): java.io.File? = filesDir
}
