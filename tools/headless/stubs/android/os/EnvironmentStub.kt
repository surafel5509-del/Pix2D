package android.os

/** Headless stand-in for Environment (tools/headless only). */
object Environment {
    const val MEDIA_MOUNTED: String = "mounted"
    fun getExternalStorageState(): String = MEDIA_MOUNTED
}
