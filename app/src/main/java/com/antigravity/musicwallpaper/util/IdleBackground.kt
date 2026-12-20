package com.antigravity.musicwallpaper.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import com.antigravity.musicwallpaper.MusicArt
import com.antigravity.musicwallpaper.WallpaperState
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException

/** The picture shown while nothing is playing. */
object IdleBackground {
    private fun file(context: Context) = File(context.filesDir, "cached_wallpaper.png")

    fun render(context: Context): MusicArt {
        val (width, height) = screenSize(context)
        val lock = load(context, width, height)
        return MusicArt(home = ImageProcessor.homeScreen(lock), lock = lock)
    }

    /** The chosen picture cropped to the screen, or a plain gradient if none was chosen. */
    private fun load(context: Context, width: Int, height: Int): Bitmap =
        BitmapFactory.decodeFile(file(context).path)
            ?.let { ImageProcessor.cropAndScale(it, width, height) }
            ?: gradient(width, height)

    /** ImageDecoder applies EXIF rotation; sampling keeps 200 MP camera photos from exhausting memory. */
    @Throws(IOException::class)
    fun save(context: Context, uri: Uri) {
        val (width, height) = screenSize(context)
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(minOf(info.size.width / width, info.size.height / height).coerceAtLeast(1))
        }
        val tmp = File(context.filesDir, "idle.tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tmp.renameTo(file(context))) throw IOException("Could not save background")
        WallpaperState.idleVersion.update { it + 1 }
    }

    private fun gradient(width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0xFF0F2027.toInt(), 0xFF203A43.toInt(), 0xFF2C5364.toInt()), null, Shader.TileMode.CLAMP
            )
        }
        Canvas(bitmap).drawPaint(paint)
        return bitmap
    }
}
