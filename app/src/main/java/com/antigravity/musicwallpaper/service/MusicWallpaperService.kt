package com.antigravity.musicwallpaper.service

import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.SurfaceHolder
import com.antigravity.musicwallpaper.MusicArt
import com.antigravity.musicwallpaper.WallpaperState
import com.antigravity.musicwallpaper.util.IdleBackground
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

class MusicWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = MusicEngine()

    inner class MusicEngine : Engine() {
        private val scope = MainScope()
        private val keyguardManager by lazy { getSystemService(KeyguardManager::class.java) }

        private var idle: MusicArt? = null

        private var currentBitmap: Bitmap? = null
        private var nextBitmap: Bitmap? = null // non-null only while crossfading
        private var animator: ValueAnimator? = null
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        private var receiverRegistered = false
        private val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) = refresh()
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            registerReceiver(screenReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            })
            receiverRegistered = true
            scope.launch {
                WallpaperState.idleVersion.collectLatest {
                    idle = withContext(Dispatchers.Default) { IdleBackground.render(this@MusicWallpaperService) }
                    refresh()
                }
            }
            scope.launch { WallpaperState.music.collect { refresh() } }
        }

        /** Moves to whichever picture belongs on screen right now. */
        private fun refresh() {
            val music = WallpaperState.music.value
            val target = (if (keyguardManager.isKeyguardLocked) music?.lock ?: idle?.lock else music?.home ?: idle?.home)
                ?: return
            if (target === (nextBitmap ?: currentBitmap)) return

            animator?.cancel()
            nextBitmap?.let { currentBitmap = it } // interrupted mid-fade: carry on from the newer picture
            if (!isVisible || currentBitmap == null) {
                currentBitmap = target
                nextBitmap = null
                draw(255)
                return
            }
            nextBitmap = target
            animator = ValueAnimator.ofInt(0, 255).apply {
                duration = 600
                addUpdateListener {
                    val alpha = it.animatedValue as Int
                    draw(alpha)
                    if (alpha == 255) {
                        currentBitmap = nextBitmap ?: currentBitmap
                        nextBitmap = null
                    }
                }
                start()
            }
        }

        private fun draw(alpha: Int) {
            val holder = surfaceHolder
            if (!holder.surface.isValid) return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockHardwareCanvas() ?: return
                val screen = Rect(0, 0, canvas.width, canvas.height)
                canvas.drawColor(Color.BLACK)
                paint.alpha = 255
                currentBitmap?.let { canvas.drawBitmap(it, null, screen, paint) }
                paint.alpha = alpha
                nextBitmap?.let { canvas.drawBitmap(it, null, screen, paint) }
            } catch (e: Exception) {
                Log.e("MusicEngine", "Error drawing frame", e)
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (e: Exception) {
                        Log.e("MusicEngine", "Error posting frame", e)
                    }
                }
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder?, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            draw(0)
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder?) {
            super.onSurfaceRedrawNeeded(holder)
            draw(0)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible) {
                refresh()
                if (nextBitmap == null) draw(255)
            }
        }

        override fun onDestroy() {
            super.onDestroy()
            // The system can tear an engine down before onCreate ever ran
            if (receiverRegistered) unregisterReceiver(screenReceiver)
            animator?.cancel()
            scope.cancel()
            // The system can hold on to a closed engine for a while; don't let it keep the pictures
            idle = null
            currentBitmap = null
            nextBitmap = null
        }
    }
}
