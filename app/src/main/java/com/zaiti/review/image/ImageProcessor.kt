package com.zaiti.review.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class InkEraseOptions(
    val eraseRed: Boolean = true,
    val eraseBlue: Boolean = true,
    val pencilCleanup: Float = 0.45f,
    val contrastBoost: Float = 0.65f
)

object ImageProcessor {

    fun loadBitmapWithExif(context: Context, uri: Uri, maxDim: Int = 2800): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while (rawW / sampleSize > maxDim * 2 || rawH / sampleSize > maxDim * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val orientation = context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }
        val rotated = if (!matrix.isIdentity) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val maxSide = max(rotated.width, rotated.height)
        if (maxSide <= maxDim) return rotated
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (rotated.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (rotated.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(rotated, targetW, targetH, true).also {
            if (it != rotated) rotated.recycle()
        }
    }

    fun rotate90(src: Bitmap): Bitmap {
        val matrix = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    /**
     * Perspective warp using 4 normalized corners in order: TopLeft, TopRight, BottomRight, BottomLeft.
     */
    fun perspectiveWarp(src: Bitmap, corners: List<PointF>): Bitmap {
        if (corners.size != 4) return src
        val w = src.width.toFloat()
        val h = src.height.toFloat()

        val tl = PointF(corners[0].x * w, corners[0].y * h)
        val tr = PointF(corners[1].x * w, corners[1].y * h)
        val br = PointF(corners[2].x * w, corners[2].y * h)
        val bl = PointF(corners[3].x * w, corners[3].y * h)

        val topW = hypot((tr.x - tl.x).toDouble(), (tr.y - tl.y).toDouble())
        val botW = hypot((br.x - bl.x).toDouble(), (br.y - bl.y).toDouble())
        val leftH = hypot((bl.x - tl.x).toDouble(), (bl.y - tl.y).toDouble())
        val rightH = hypot((br.x - tr.x).toDouble(), (br.y - tr.y).toDouble())

        val outW = max(topW, botW).roundToInt().coerceIn(200, 2400)
        val outH = max(leftH, rightH).roundToInt().coerceIn(150, 2400)

        val srcPts = floatArrayOf(
            tl.x, tl.y,
            tr.x, tr.y,
            br.x, br.y,
            bl.x, bl.y
        )
        val dstPts = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix()
        matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, matrix, paint)
        return out
    }

    /**
     * Erases red/blue pen ink, removes uneven lighting/shadows via local adaptive
     * paper background estimation, and sharpens dark printed text.
     */
    fun eraseHandwriting(src: Bitmap, options: InkEraseOptions): Bitmap {
        val w = src.width
        val h = src.height
        val total = w * h
        val pixels = IntArray(total)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val paperWhite = Color.rgb(252, 252, 250)
        val lumaArr = IntArray(total)
        val isInk = BooleanArray(total)
        val hsv = FloatArray(3)

        // Pass 1: detect colored ink and compute grayscale luminance
        for (i in 0 until total) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF

            Color.RGBToHSV(r, g, b, hsv)
            val hue = hsv[0]
            val sat = hsv[1]
            val valBr = hsv[2]

            val isRedInk = options.eraseRed &&
                (hue <= 28f || hue >= 325f) &&
                sat >= 0.16f &&
                valBr >= 0.18f

            val isBlueInk = options.eraseBlue &&
                (hue in 170f..265f) &&
                sat >= 0.15f &&
                valBr >= 0.18f

            if (isRedInk || isBlueInk) {
                isInk[i] = true
            }
            lumaArr[i] = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
        }

        // Pass 2: 4x downsampled block-max to estimate true local paper brightness (ignoring thin text)
        val step = 4
        val bw = (w + step - 1) / step
        val bh = (h + step - 1) / step
        val blockMax = IntArray(bw * bh)

        for (by in 0 until bh) {
            val y0 = by * step
            val y1 = min(y0 + step, h)
            for (bx in 0 until bw) {
                val x0 = bx * step
                val x1 = min(x0 + step, w)
                var maxL = -1
                for (y in y0 until y1) {
                    val rowOffset = y * w
                    for (x in x0 until x1) {
                        val idx = rowOffset + x
                        if (!isInk[idx]) {
                            val l = lumaArr[idx]
                            if (l > maxL) maxL = l
                        }
                    }
                }
                blockMax[by * bw + bx] = if (maxL >= 0) maxL else 220
            }
        }

        // Pass 3: 2D integral image over blockMax to compute smooth local background
        val stride = bw + 1
        val sat = LongArray((bw + 1) * (bh + 1))
        for (by in 0 until bh) {
            var rowSum = 0L
            val blockRow = by * bw
            val satPrevRow = by * stride
            val satCurRow = (by + 1) * stride
            for (bx in 0 until bw) {
                rowSum += blockMax[blockRow + bx]
                sat[satCurRow + bx + 1] = sat[satPrevRow + bx + 1] + rowSum
            }
        }

        val radius = (min(bw, bh) / 10).coerceIn(6, 20)
        val localBg = FloatArray(bw * bh)
        for (by in 0 until bh) {
            val y1 = max(0, by - radius)
            val y2 = min(bh - 1, by + radius)
            val satY1 = y1 * stride
            val satY2 = (y2 + 1) * stride
            val rowH = y2 - y1 + 1
            for (bx in 0 until bw) {
                val x1 = max(0, bx - radius)
                val x2 = min(bw - 1, bx + radius)
                val sum = sat[satY2 + x2 + 1] - sat[satY1 + x2 + 1] - sat[satY2 + x1] + sat[satY1 + x1]
                val count = rowH * (x2 - x1 + 1)
                localBg[by * bw + bx] = (sum.toFloat() / count.toFloat()).coerceAtLeast(40f)
            }
        }

        // Pass 4: shadow-normalized thresholding & anti-aliased printed text sharpening
        val cutoff = (0.93f - options.pencilCleanup * 0.25f).coerceIn(0.66f, 0.95f)
        val contrast = 1f + options.contrastBoost * 1.4f

        for (y in 0 until h) {
            val rowOffset = y * w
            val bgRowOffset = (y / step) * bw
            for (x in 0 until w) {
                val idx = rowOffset + x
                if (isInk[idx]) {
                    pixels[idx] = paperWhite
                    continue
                }
                val bg = localBg[bgRowOffset + (x / step)]
                val ratio = lumaArr[idx].toFloat() / bg
                if (ratio >= cutoff) {
                    pixels[idx] = paperWhite
                } else {
                    val normalized = (ratio / cutoff).coerceIn(0f, 1f)
                    val darkened = normalized.toDouble().pow(contrast.toDouble()).toFloat()
                    val outGray = (darkened * 225f).roundToInt().coerceIn(12, 245)
                    pixels[idx] = Color.rgb(outGray, outGray, outGray)
                }
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }
}
