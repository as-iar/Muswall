package com.antigravity.musicwallpaper.service

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.SurfaceHolder
import com.antigravity.musicwallpaper.WallpaperEvent
import com.antigravity.musicwallpaper.WallpaperState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import java.io.File

class MusicWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine {
        return MusicEngine()
    }

    inner class MusicEngine : Engine() {
        private val engineJob = SupervisorJob()
        private val engineScope = CoroutineScope(Dispatchers.Main + engineJob)

        private var currentBitmap: Bitmap? = null
        private var nextBitmap: Bitmap? = null
        
        private var homeBitmapCache: Bitmap? = null
        private var lockBitmapCache: Bitmap? = null

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var fadeAlpha = 255
        private var animator: ValueAnimator? = null

        private val keyguardManager by lazy { getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager }
        private var isLocked = false

        private val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT -> {
                        updateScreenStateAndDraw()
                    }
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            registerReceiver(screenReceiver, filter)

            engineScope.launch {
                WallpaperState.currentEvent.collectLatest { event ->
                    handleWallpaperEvent(event)
                }
            }
        }

        private suspend fun handleWallpaperEvent(event: WallpaperEvent) {
            when (event) {
                is WallpaperEvent.RestoreDefault -> {
                    val cachedFile = File(filesDir, "cached_wallpaper.png")
                    val bitmap = if (cachedFile.exists()) {
                        withContext(Dispatchers.IO) { BitmapFactory.decodeFile(cachedFile.absolutePath) }
                    } else null
                    
                    if (bitmap != null) {
                        try {
                            val windowManager = getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
                            val metrics = android.util.DisplayMetrics()
                            windowManager.defaultDisplay.getRealMetrics(metrics)
                            val screenWidth = metrics.widthPixels
                            val screenHeight = metrics.heightPixels
                            
                            val croppedBg = com.antigravity.musicwallpaper.util.ImageProcessor.cropToMatchAspectRatio(bitmap, screenWidth, screenHeight)
                            val scaledLockscreen = Bitmap.createScaledBitmap(croppedBg, screenWidth, screenHeight, true)
                            val blurredHomescreen = com.antigravity.musicwallpaper.util.ImageProcessor.fastBlur(scaledLockscreen, 8, false)
                            
                            homeBitmapCache = blurredHomescreen
                            lockBitmapCache = scaledLockscreen
                        } catch (e: Exception) {
                            homeBitmapCache = bitmap
                            lockBitmapCache = bitmap
                        }
                        updateScreenStateAndDraw()
                    }
                }
                is WallpaperEvent.UpdateMusicWallpaper -> {
                    homeBitmapCache = event.homeBitmap
                    lockBitmapCache = event.lockBitmap ?: event.homeBitmap
                    updateScreenStateAndDraw()
                }
            }
        }

        private fun updateScreenStateAndDraw() {
            val wasLocked = isLocked
            isLocked = keyguardManager.isKeyguardLocked

            val targetBitmap = if (isLocked) lockBitmapCache else homeBitmapCache

            if (targetBitmap != null) {
                // If the screen state changed while music is playing, crossfade between lock and home!
                if (currentBitmap != targetBitmap && fadeAlpha == 255) {
                    crossfadeTo(targetBitmap)
                } else if (currentBitmap == null) {
                    crossfadeTo(targetBitmap)
                }
            }
        }

        private fun crossfadeTo(newBitmap: Bitmap?) {
            if (newBitmap == currentBitmap) return

            nextBitmap = newBitmap
            animator?.cancel()

            animator = ValueAnimator.ofInt(0, 255).apply {
                duration = 600 // Smooth 600ms crossfade
                addUpdateListener { animation ->
                    fadeAlpha = animation.animatedValue as Int
                    drawFrame()
                }
                start()
            }
        }

        private fun drawFrame() {
            val holder = surfaceHolder ?: return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    // CRITICAL: Always wipe the recycled canvas clean to black first,
                    // otherwise leftover fragments of the last played album artwork bleed
                    // into the margins forever if the new image isn't perfectly opaque.
                    canvas.drawColor(Color.BLACK)

                    // Draw base layer
                    if (currentBitmap != null && !currentBitmap!!.isRecycled) {
                        paint.alpha = 255
                        canvas.drawBitmap(currentBitmap!!, 0f, 0f, paint)
                    }

                    // Draw fading next layer
                    if (nextBitmap != null && !nextBitmap!!.isRecycled) {
                        paint.alpha = fadeAlpha
                        canvas.drawBitmap(nextBitmap!!, 0f, 0f, paint)
                    }

                    // Once fade completes, swap buffers in memory
                    if (fadeAlpha == 255 && nextBitmap != null) {
                        currentBitmap = nextBitmap
                        nextBitmap = null
                    }
                }
            } catch (e: Exception) {
                Log.e("MusicEngine", "Error drawing frame", e)
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (e: Exception) {
                        Log.e("MusicEngine", "Error posting canvas", e)
                    }
                }
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible) {
                updateScreenStateAndDraw()
                drawFrame()
            }
        }

        override fun onDestroy() {
            super.onDestroy()
            unregisterReceiver(screenReceiver)
            engineJob.cancel()
            animator?.cancel()
        }
    }
}
