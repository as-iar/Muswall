package com.antigravity.musicwallpaper.util

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class WallpaperController(private val context: Context) {

    private val wallpaperManager = WallpaperManager.getInstance(context)
    private val cachedWallpaperFile = File(context.filesDir, "cached_wallpaper.png")

    @android.annotation.SuppressLint("MissingPermission")
    suspend fun cacheCurrentWallpaper() {
        withContext(Dispatchers.IO) {
            try {
                if (cachedWallpaperFile.exists()) {
                    return@withContext
                }

                val drawable: Drawable? = wallpaperManager.drawable
                if (drawable != null) {
                    val bitmap = drawableToBitmap(drawable)
                    FileOutputStream(cachedWallpaperFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    Log.d("WallpaperController", "Cached original wallpaper")
                }
            } catch (e: SecurityException) {
                Log.e("WallpaperController", "Missing permissions to read wallpaper", e)
            } catch (e: Exception) {
                Log.e("WallpaperController", "Error caching wallpaper", e)
            }
            Unit
        }
    }

    suspend fun setMusicWallpaper(bitmap: Bitmap, setOnHome: Boolean, setOnLock: Boolean) {
        withContext(Dispatchers.IO) {
            try {
                var flags = 0
                if (setOnHome) flags = flags or WallpaperManager.FLAG_SYSTEM
                if (setOnLock) flags = flags or WallpaperManager.FLAG_LOCK
                
                if (flags != 0) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        wallpaperManager.setBitmap(bitmap, null, true, flags)
                    } else {
                        wallpaperManager.setBitmap(bitmap)
                    }
                }
            } catch (e: Exception) {
                Log.e("WallpaperController", "Error setting wallpaper", e)
            }
            Unit
        }
    }

    suspend fun restoreOriginalWallpaper(setOnHome: Boolean, setOnLock: Boolean) {
        withContext(Dispatchers.IO) {
            try {
                if (cachedWallpaperFile.exists()) {
                    val cacheBitmap = android.graphics.BitmapFactory.decodeFile(cachedWallpaperFile.absolutePath)
                    if (cacheBitmap != null) {
                        setMusicWallpaper(cacheBitmap, setOnHome, setOnLock)
                        cachedWallpaperFile.delete()
                        Log.d("WallpaperController", "Restored original wallpaper")
                    }
                } else {
                    Log.d("WallpaperController", "No cached wallpaper found to restore")
                }
            } catch (e: Exception) {
                Log.e("WallpaperController", "Error restoring wallpaper", e)
            }
            Unit
        }
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable) {
            if (drawable.bitmap != null) {
                return drawable.bitmap
            }
        }
        val bitmap = if (drawable.intrinsicWidth <= 0 || drawable.intrinsicHeight <= 0) {
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) 
        } else {
            Bitmap.createBitmap(drawable.intrinsicWidth, drawable.intrinsicHeight, Bitmap.Config.ARGB_8888)
        }
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
