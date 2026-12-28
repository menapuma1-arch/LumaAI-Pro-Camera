package com.lumaai.camera.processing

import android.graphics.Bitmap
import kotlin.math.abs

/**
 * Multi-Frame Burst Stacking & Ghost-Rejection Merger.
 * Averages multiple sensor frames in floating-point precision to genuinely reduce
 * random ISO read noise and recover clean shadow dynamic range in Night/HDR captures.
 */
object MultiFrameMerger {

    fun mergeFrames(frames: List<Bitmap>): Bitmap {
        require(frames.isNotEmpty()) { "At least one frame is required" }
        if (frames.size == 1) return frames.first()

        val base = frames.first()
        val width = base.width
        val height = base.height
        val total = width * height

        val basePixels = IntArray(total)
        base.getPixels(basePixels, 0, width, 0, 0, width, height)

        val accR = FloatArray(total)
        val accG = FloatArray(total)
        val accB = FloatArray(total)
        val accW = FloatArray(total)

        // Anchor frame always has full weight
        for (i in 0 until total) {
            val c = basePixels[i]
            accR[i] = ((c ushr 16) and 0xFF).toFloat()
            accG[i] = ((c ushr 8) and 0xFF).toFloat()
            accB[i] = (c and 0xFF).toFloat()
            accW[i] = 1.0f
        }

        val framePixels = IntArray(total)
        val ghostThreshold = 42 // Reject pixels with strong motion to prevent ghosting

        for (fIndex in 1 until frames.size) {
            val frame = frames[fIndex]
            val aligned = if (frame.width == width && frame.height == height) {
                frame
            } else {
                Bitmap.createScaledBitmap(frame, width, height, true)
            }
            aligned.getPixels(framePixels, 0, width, 0, 0, width, height)

            for (i in 0 until total) {
                val bc = basePixels[i]
                val fc = framePixels[i]

                val br = (bc ushr 16) and 0xFF
                val bg = (bc ushr 8) and 0xFF
                val bb = bc and 0xFF

                val fr = (fc ushr 16) and 0xFF
                val fg = (fc ushr 8) and 0xFF
                val fb = fc and 0xFF

                val diff = (abs(fr - br) + abs(fg - bg) + abs(fb - bb)) / 3
                if (diff < ghostThreshold) {
                    val weight = 1f - (diff.toFloat() / ghostThreshold) * 0.6f
                    accR[i] += fr * weight
                    accG[i] += fg * weight
                    accB[i] += fb * weight
                    accW[i] += weight
                }
            }

            if (aligned !== frame) aligned.recycle()
        }

        val outPixels = IntArray(total)
        for (i in 0 until total) {
            val w = accW[i]
            val r = (accR[i] / w).toInt().coerceIn(0, 255)
            val g = (accG[i] / w).toInt().coerceIn(0, 255)
            val b = (accB[i] / w).toInt().coerceIn(0, 255)
            outPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        return Bitmap.createBitmap(outPixels, width, height, Bitmap.Config.ARGB_8888)
    }

    /**
     * Pure pixel-array helper for fast JUnit verification without Android Bitmap dependencies.
     */
    fun mergeArgbArrays(frames: List<IntArray>, ghostThreshold: Int = 42): IntArray {
        require(frames.isNotEmpty())
        val base = frames.first()
        val total = base.size
        val out = IntArray(total)

        for (i in 0 until total) {
            val bc = base[i]
            val br = (bc ushr 16) and 0xFF
            val bg = (bc ushr 8) and 0xFF
            val bb = bc and 0xFF

            var sr = br.toFloat()
            var sg = bg.toFloat()
            var sb = bb.toFloat()
            var sw = 1.0f

            for (f in 1 until frames.size) {
                val fc = frames[f][i]
                val fr = (fc ushr 16) and 0xFF
                val fg = (fc ushr 8) and 0xFF
                val fb = fc and 0xFF
                val diff = (abs(fr - br) + abs(fg - bg) + abs(fb - bb)) / 3
                if (diff < ghostThreshold) {
                    val w = 1f - (diff.toFloat() / ghostThreshold) * 0.6f
                    sr += fr * w
                    sg += fg * w
                    sb += fb * w
                    sw += w
                }
            }
            val r = (sr / sw).toInt().coerceIn(0, 255)
            val g = (sg / sw).toInt().coerceIn(0, 255)
            val b = (sb / sw).toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }
}
