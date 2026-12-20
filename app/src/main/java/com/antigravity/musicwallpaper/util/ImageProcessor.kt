package com.antigravity.musicwallpaper.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.max
import kotlin.math.roundToInt

object ImageProcessor {

    fun prepareLockScreenWallpaper(
        source: Bitmap,
        screenWidth: Int,
        screenHeight: Int,
        blurRadius: Float
    ): Bitmap {
        // 1. Create heavily blurred background that fully covers the screen
        val background = createBlurredBackground(source, screenWidth, screenHeight, blurRadius)
        
        // 2. Draw the sharp album art on top
        return overlayArtwork(background, source)
    }

    fun prepareHomeScreenWallpaper(
        source: Bitmap,
        screenWidth: Int,
        screenHeight: Int,
        blurRadius: Float
    ): Bitmap {
        // 1. Get the unified image (blurred background + sharp artwork)
        val unified = prepareLockScreenWallpaper(source, screenWidth, screenHeight, blurRadius)
        
        // 2. Apply a slight overall blur to the whole thing for the homescreen
        // A radius of 8 is a good "slight" blur to keep icons readable but keep the art recognizable
        return fastBlur(unified, 8)
    }

    fun prepareIdleBackground(source: Bitmap, screenWidth: Int, screenHeight: Int): Bitmap {
        // 1. Create a massive, extremely blurred backdrop to fill any gap precisely.
        val blurredBg = createBlurredBackground(source, screenWidth, screenHeight, 25f)

        val result = Bitmap.createBitmap(screenWidth, screenHeight, blurredBg.config)
        val canvas = Canvas(result)
        canvas.drawBitmap(blurredBg, 0f, 0f, null)

        // 2. Scale the original wallpaper strictly via Aspect-Fit exactly so no important parts are cropped.
        val sourceRatio = source.width.toFloat() / source.height.toFloat()
        val screenRatio = screenWidth.toFloat() / screenHeight.toFloat()

        var fitWidth = screenWidth
        var fitHeight = screenHeight

        if (sourceRatio > screenRatio) {
            fitHeight = (screenWidth / sourceRatio).toInt()
        } else {
            fitWidth = (screenHeight * sourceRatio).toInt()
        }

        val fitOverlay = Bitmap.createScaledBitmap(source, fitWidth, fitHeight, true)
        val left = (screenWidth - fitWidth) / 2f
        val top = (screenHeight - fitHeight) / 2f

        canvas.drawBitmap(fitOverlay, left, top, null)
        return result
    }

    private fun createBlurredBackground(source: Bitmap, screenWidth: Int, screenHeight: Int, blurRadius: Float): Bitmap {
        // Crop the source to match the screen's aspect ratio
        var bg = cropToMatchAspectRatio(source, screenWidth, screenHeight)
        bg = Bitmap.createScaledBitmap(bg, screenWidth, screenHeight, true)
        
        // Apply heavy blur
        val radius = max(1, blurRadius.roundToInt())
        bg = fastBlur(bg, radius)
        return bg
    }

    private fun overlayArtwork(background: Bitmap, overlay: Bitmap): Bitmap {
        val result = Bitmap.createBitmap(background.width, background.height, background.config)
        val canvas = Canvas(result)
        canvas.drawBitmap(background, 0f, 0f, null)

        // Artwork width to be 80% of screen width
        val targetOverlayWidth = (background.width * 0.8f).toInt()
        val scale = targetOverlayWidth.toFloat() / overlay.width.toFloat()
        val targetOverlayHeight = (overlay.height * scale).toInt()

        val scaledOverlay = Bitmap.createScaledBitmap(overlay, targetOverlayWidth, targetOverlayHeight, true)

        val left = (background.width - targetOverlayWidth) / 2f
        // Shift it down by 15% of the screen height to avoid the system clock
        val top = ((background.height - targetOverlayHeight) / 2f) + (background.height * 0.15f)

        // Provide a subtle drop shadow
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.setShadowLayer(30f, 0f, 15f, 0x80000000.toInt())
        
        canvas.drawBitmap(scaledOverlay, left, top, paint)
        return result
    }

    fun cropToMatchAspectRatio(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        val sourceRatio = source.width.toFloat() / source.height.toFloat()
        val targetRatio = targetWidth.toFloat() / targetHeight.toFloat()

        var cropWidth = source.width
        var cropHeight = source.height

        if (sourceRatio > targetRatio) {
            cropWidth = (source.height * targetRatio).toInt()
        } else {
            cropHeight = (source.width / targetRatio).toInt()
        }

        val x = (source.width - cropWidth) / 2
        val y = (source.height - cropHeight) / 2

        return Bitmap.createBitmap(source, x, y, cropWidth, cropHeight)
    }

    /**
     * Stack Blur Algorithm by Mario Klingemann <mario@quasimondo.com>
     */
    fun fastBlur(sentBitmap: Bitmap, radius: Int, canReuseInBitmap: Boolean = false): Bitmap {
        val bitmap: Bitmap = if (canReuseInBitmap) {
            sentBitmap
        } else {
            sentBitmap.copy(sentBitmap.config, true)
        }

        if (radius < 1) return bitmap

        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)

        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = radius + radius + 1
        val r = IntArray(wh)
        val g = IntArray(wh)
        val b = IntArray(wh)
        var rsum: Int
        var gsum: Int
        var bsum: Int
        var x: Int
        var y: Int
        var i: Int
        var p: Int
        var yp: Int
        var yi: Int
        var yw: Int
        val vmin = IntArray(max(w, h))
        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        for (i in 0 until 256 * divsum) {
            dv[i] = i / divsum
        }

        yi = 0
        yw = 0
        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int
        var stackstart: Int
        var sir: IntArray
        var rbs: Int
        var r1 = radius + 1
        var routsum: Int
        var goutsum: Int
        var boutsum: Int
        var rinsum: Int
        var ginsum: Int
        var binsum: Int

        for (y in 0 until h) {
            bsum = 0; gsum = 0; rsum = 0
            boutsum = 0; goutsum = 0; routsum = 0
            binsum = 0; ginsum = 0; rinsum = 0
            for (i in -radius..radius) {
                p = pix[yi + Math.min(wm, Math.max(i, 0))]
                sir = stack[i + radius]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = (p and 0x0000ff)
                rbs = r1 - Math.abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                } else {
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                }
            }
            stackpointer = radius
            for (x in 0 until w) {
                r[yi] = dv[rsum]
                g[yi] = dv[gsum]
                b[yi] = dv[bsum]
                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]
                goutsum -= sir[1]
                boutsum -= sir[2]
                if (y == 0) {
                    vmin[x] = Math.min(x + radius + 1, wm)
                }
                p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = (p and 0x0000ff)
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
                rsum += rinsum
                gsum += ginsum
                bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[(stackpointer % div)]
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
                rinsum -= sir[0]
                ginsum -= sir[1]
                binsum -= sir[2]
                yi++
            }
            yw += w
        }
        for (x in 0 until w) {
            bsum = 0; gsum = 0; rsum = 0
            boutsum = 0; goutsum = 0; routsum = 0
            binsum = 0; ginsum = 0; rinsum = 0
            yp = -radius * w
            for (i in -radius..radius) {
                yi = Math.max(0, yp) + x
                sir = stack[i + radius]
                sir[0] = r[yi]
                sir[1] = g[yi]
                sir[2] = b[yi]
                rbs = r1 - Math.abs(i)
                rsum += r[yi] * rbs
                gsum += g[yi] * rbs
                bsum += b[yi] * rbs
                if (i > 0) {
                    rinsum += sir[0]
                    ginsum += sir[1]
                    binsum += sir[2]
                } else {
                    routsum += sir[0]
                    goutsum += sir[1]
                    boutsum += sir[2]
                }
                if (i < hm) {
                    yp += w
                }
            }
            yi = x
            stackpointer = radius
            for (y in 0 until h) {
                pix[yi] = (-0x1000000 and pix[yi]) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum
                gsum -= goutsum
                bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]
                goutsum -= sir[1]
                boutsum -= sir[2]
                if (x == 0) {
                    vmin[y] = Math.min(y + r1, hm) * w
                }
                p = x + vmin[y]
                sir[0] = r[p]
                sir[1] = g[p]
                sir[2] = b[p]
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
                rsum += rinsum
                gsum += ginsum
                bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer]
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
                rinsum -= sir[0]
                ginsum -= sir[1]
                binsum -= sir[2]
                yi += w
            }
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
        return bitmap
    }
}
