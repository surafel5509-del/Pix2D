package com.pix2d.engine.utils

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.pix2d.engine.math.Color
import java.io.File

object BitmapUtils {
    fun loadScaled(file: File, maxSize: Int = 1024): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxSize || bounds.outHeight / sample > maxSize) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (e: Exception) { null }
    }
    fun fitCenter(source: Bitmap, width: Int, height: Int): Bitmap {
        val scale = minOf(width.toFloat() / source.width, height.toFloat() / source.height)
        val newWidth = (source.width * scale).toInt().coerceAtLeast(1)
        val newHeight = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, newWidth, newHeight, true)
    }
    fun tint(source: Bitmap, color: Color): Bitmap {
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = android.graphics.Canvas(output)
        val paint = android.graphics.Paint()
        paint.colorFilter = android.graphics.PorterDuffColorFilter(color.toInt(), android.graphics.PorterDuff.Mode.MULTIPLY)
        canvas.drawBitmap(output, 0f, 0f, paint)
        return output
    }
}
