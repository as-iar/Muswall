package com.antigravity.musicwallpaper.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.util.DisplayMetrics
import android.view.WindowManager
import kotlin.math.max
import kotlin.math.roundToInt

/** As fractions of the screen width: how far the cover's edge fades inwards, and its colours spill outwards. */
private const val FEATHER = 0.11f
private const val HALO = 0.3f

@Suppress("DEPRECATION") // the replacement needs a visual context, which services do not have
fun screenSize(context: Context): Pair<Int, Int> {
    val metrics = DisplayMetrics()
    (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
    return metrics.widthPixels to metrics.heightPixels
}

object ImageProcessor {

    /**
     * Artwork that melts into a glow of its own colours. Three layers: the far glow, a halo that
     * carries the cover's edge colours outwards, and the sharp cover with its edges faded out.
     */
    fun albumArt(art: Bitmap, width: Int, height: Int, strength: Float): Bitmap {
        val coverWidth = width * 0.8f
        val coverHeight = coverWidth * art.height / art.width
        val cover = RectF(0f, 0f, coverWidth, coverHeight).apply {
            offset((width - coverWidth) / 2, (height - coverHeight) / 2)
        }

        // The soft layers are made tiny and scaled up: a full-size blur needs tens of MB.
        val glowRadius = strength * 12 // strength is the 1..25 setting; lower keeps more detail
        val factor = (glowRadius / 16).roundToInt().coerceIn(4, 16)
        val backdrop = glow(art, width / factor, height / factor, (glowRadius / factor).roundToInt())
        val halo = halo(art, backdrop.width, backdrop.height, cover, 1f / factor, width * HALO)
        Canvas(backdrop).drawBitmap(halo, 0f, 0f, null)
        halo.recycle()

        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawBitmap(backdrop, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
        backdrop.recycle()

        canvas.saveLayer(cover, null)
        canvas.drawBitmap(art, null, cover, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.fadeEdges(cover, width * FEATHER)
        canvas.restore()
        return result
    }

    /** The artwork stretched over the screen, blurred to plain colour and slightly darkened for legibility. */
    private fun glow(art: Bitmap, width: Int, height: Int, radius: Int): Bitmap {
        val filled = cropAndScale(art, width, height)
        val blurred = fastBlur(filled, radius.coerceAtLeast(1))
        if (filled !== art) filled.recycle()
        val colors = ColorMatrix().apply {
            setSaturation(1.35f)
            postConcat(ColorMatrix().apply { setScale(0.75f, 0.75f, 0.75f, 1f) })
        }
        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(result).drawBitmap(blurred, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(colors) })
        blurred.recycle()
        return result
    }

    /** The cover's outermost colours continued outwards, fading away [reach] pixels from its edge. */
    private fun halo(art: Bitmap, width: Int, height: Int, cover: RectF, scale: Float, reach: Float): Bitmap {
        val extended = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(Matrix().apply {
            setRectToRect(RectF(0f, 0f, art.width.toFloat(), art.height.toFloat()), cover, Matrix.ScaleToFit.FILL)
            postScale(scale, scale)
        })
        Canvas(extended).drawPaint(Paint(Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
        val blurred = fastBlur(extended, (reach * 0.4f * scale).roundToInt().coerceAtLeast(1))
        extended.recycle()
        val area = RectF(cover).apply { inset(-reach, -reach) }
        area.set(area.left * scale, area.top * scale, area.right * scale, area.bottom * scale)
        Canvas(blurred).fadeEdges(area, reach * scale)
        return blurred
    }

    /** Fades what is already drawn to transparent over the outer [feather] pixels of [area]. */
    private fun Canvas.fadeEdges(area: RectF, feather: Float) {
        val steps = 8
        val ramp = FloatArray(steps + 1) { it / steps.toFloat() }
        val alphas = ramp.map { t -> (255 * t * t * (3 - 2 * t)).roundToInt() shl 24 } // smoothstep
        val colors = (alphas + alphas.reversed()).toIntArray()
        fun stops(length: Float) = (feather / length).coerceAtMost(0.5f).let { f ->
            (ramp.map { it * f } + ramp.reversed().map { 1 - it * f }).toFloatArray()
        }
        val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        paint.shader = LinearGradient(area.left, 0f, area.right, 0f, colors, stops(area.width()), Shader.TileMode.CLAMP)
        drawPaint(paint)
        paint.shader = LinearGradient(0f, area.top, 0f, area.bottom, colors, stops(area.height()), Shader.TileMode.CLAMP)
        drawPaint(paint)
    }

    fun cropAndScale(source: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        val targetRatio = targetWidth.toFloat() / targetHeight
        var cropWidth = source.width
        var cropHeight = source.height
        if (source.width.toFloat() / source.height > targetRatio) {
            cropWidth = (source.height * targetRatio).toInt().coerceAtLeast(1)
        } else {
            cropHeight = (source.width / targetRatio).toInt().coerceIn(1, source.height)
        }
        val cropped = Bitmap.createBitmap(
            source, (source.width - cropWidth) / 2, (source.height - cropHeight) / 2, cropWidth, cropHeight
        )
        val scaled = Bitmap.createScaledBitmap(cropped, targetWidth, targetHeight, true)
        if (cropped !== source && cropped !== scaled) cropped.recycle()
        return scaled
    }

    /**
     * Stack Blur Algorithm by Mario Klingemann <mario@quasimondo.com>
     */
    private fun fastBlur(sentBitmap: Bitmap, radius: Int): Bitmap {
        val bitmap = sentBitmap.copy(Bitmap.Config.ARGB_8888, true)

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
