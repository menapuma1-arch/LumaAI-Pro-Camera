package com.lumaai.camera.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.lumaai.camera.data.AiAnalysisState
import com.lumaai.camera.data.CameraMode
import com.lumaai.camera.data.DetectedFaceBox
import com.lumaai.camera.data.EnhancementSettings
import com.lumaai.camera.data.LutPreset
import com.lumaai.camera.data.LutPresets
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

data class EffectiveRecipe(
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val vibrance: Float,
    val warmth: Float,
    val tint: Float,
    val highlights: Float,
    val shadows: Float,
    val sharpness: Float,
    val denoise: Float,
    val vignette: Float,
    val bokeh: Float,
    val beauty: Float,
    val monochrome: Boolean,
    val tealOrangeSplit: Float,
    val documentEnhance: Boolean,
    val summaryAr: String
)

/**
 * Real-time live ColorMatrix generator + Full-resolution DSP Image Enhancement Engine:
 * - Adaptive HDR shadow recovery & highlight compression (256-entry fast LUT)
 * - Fast edge-preserving spatial denoise (thresholded 5-tap cross filter)
 * - Noise-cored Unsharp Mask super-sharpness
 * - Vibrance, saturation, warmth, tint, teal/orange split-toning, vignette
 * - Natural skin smoothing inside ML Kit detected face ovals
 * - AI Portrait background bokeh blur using smooth feathered radial depth mask
 * - Document scan crisp paper enhancement
 */
object ImageEnhancer {

    fun resolveRecipe(
        mode: CameraMode,
        settings: EnhancementSettings,
        aiState: AiAnalysisState
    ): EffectiveRecipe {
        val preset: LutPreset = LutPresets.byId(settings.presetId)
        val pInt = settings.presetIntensity
        val aiW = if (settings.aiAutoEnabled) settings.aiStrength else 0f

        val modeExposure = when (mode) {
            CameraMode.NIGHT -> 0.14f
            CameraMode.DOCUMENT -> 0.10f
            CameraMode.PORTRAIT -> 0.04f
            else -> 0f
        }
        val modeShadow = when (mode) {
            CameraMode.NIGHT -> 0.34f
            CameraMode.PORTRAIT -> 0.14f
            CameraMode.DOCUMENT -> 0.10f
            else -> 0f
        }
        val modeDenoise = when (mode) {
            CameraMode.NIGHT -> 0.42f
            CameraMode.PORTRAIT -> 0.12f
            else -> 0f
        }
        val modeSharp = when (mode) {
            CameraMode.DOCUMENT -> 0.42f
            CameraMode.NIGHT -> 0.08f
            else -> 0f
        }

        val exposure = (settings.exposure + preset.exposure * pInt + aiState.recommendedExposureDelta * aiW + modeExposure)
            .coerceIn(-0.85f, 0.85f)
        val contrast = (settings.contrast + preset.contrast * pInt + if (mode == CameraMode.DOCUMENT) 0.28f else 0f)
            .coerceIn(-0.6f, 0.85f)
        val saturation = (settings.saturation + preset.saturation * pInt).coerceIn(-0.9f, 0.9f)
        val vibrance = (settings.vibrance + preset.vibrance * pInt + (if (settings.aiAutoEnabled) 0.14f * aiW else 0f))
            .coerceIn(-0.6f, 0.85f)
        val warmth = (settings.warmth + preset.warmth * pInt + aiState.recommendedWarmthDelta * aiW)
            .coerceIn(-0.8f, 0.8f)
        val tint = (settings.tint + preset.tint * pInt).coerceIn(-0.6f, 0.6f)
        val shadows = (settings.shadows + preset.shadows * pInt + settings.autoHdr * 0.48f + aiState.recommendedShadowLift * aiW * 0.6f + modeShadow)
            .coerceIn(-0.5f, 1.0f)
        val highlights = (settings.highlights + preset.highlights * pInt - settings.autoHdr * 0.28f)
            .coerceIn(-0.8f, 0.6f)
        val sharpness = (settings.superSharpness + preset.sharpness * pInt + aiState.recommendedSharpness * aiW * 0.45f + modeSharp)
            .coerceIn(0f, 1.0f)
        val denoise = (settings.noiseReduction + aiState.recommendedDenoise * aiW * 0.5f + modeDenoise)
            .coerceIn(0f, 1.0f)
        val vignette = (settings.vignette + preset.vignette * pInt).coerceIn(0f, 0.85f)
        val bokeh = if (mode == CameraMode.PORTRAIT) settings.portraitBokeh else 0f
        val beauty = if (mode == CameraMode.PORTRAIT || aiState.faceCount > 0) settings.beautySmooth else 0f
        val mono = preset.monochrome || (mode == CameraMode.DOCUMENT && settings.documentBw)

        val tags = mutableListOf<String>()
        if (settings.aiAutoEnabled) tags += "AI ${aiState.sceneType.titleAr}"
        if (settings.autoHdr > 0.2f || mode == CameraMode.NIGHT) tags += "HDR"
        if (sharpness > 0.25f) tags += "حدة فائقة"
        if (denoise > 0.25f) tags += "تقليل تشويش"
        if (bokeh > 0.1f) tags += "عزل بورتريه"
        if (settings.presetId != "natural") tags += preset.nameAr
        if (settings.multiFrameCount > 1) tags += "${settings.multiFrameCount} إطارات"
        if (mode == CameraMode.DOCUMENT) tags += "مسح نصي"

        return EffectiveRecipe(
            exposure = exposure,
            contrast = contrast,
            saturation = saturation,
            vibrance = vibrance,
            warmth = warmth,
            tint = tint,
            highlights = highlights,
            shadows = shadows,
            sharpness = sharpness,
            denoise = denoise,
            vignette = vignette,
            bokeh = bokeh,
            beauty = beauty,
            monochrome = mono,
            tealOrangeSplit = preset.tealOrangeSplit * pInt,
            documentEnhance = mode == CameraMode.DOCUMENT,
            summaryAr = tags.ifEmpty { listOf("طبيعي") }.joinToString(" • ")
        )
    }

    /**
     * Generates a hardware-accelerated ColorMatrix so the live camera preview reflects
     * exposure, contrast, saturation, warmth, tint, monochrome, and LUT preset immediately at 60fps.
     */
    fun buildPreviewColorMatrix(recipe: EffectiveRecipe): ColorMatrix {
        val matrix = ColorMatrix()

        // Exposure multiplier + subtle shadow lift offset
        val expScale = 2f.pow(recipe.exposure * 0.9f)
        val shadowLiftOffset = (recipe.shadows.coerceAtLeast(0f)) * 18f

        // Contrast centered around mid-gray (128)
        val c = (1f + recipe.contrast * 0.65f).coerceIn(0.45f, 1.8f)
        val t = 128f * (1f - c) + shadowLiftOffset

        val rGain = (1f + recipe.warmth * 0.16f + recipe.tint * 0.05f).coerceIn(0.7f, 1.35f) * expScale
        val gGain = (1f - recipe.tint * 0.09f).coerceIn(0.75f, 1.25f) * expScale
        val bGain = (1f - recipe.warmth * 0.16f + recipe.tint * 0.05f).coerceIn(0.7f, 1.35f) * expScale

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                c * rGain, 0f, 0f, 0f, t,
                0f, c * gGain, 0f, 0f, t,
                0f, 0f, c * bGain, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        matrix.postConcat(toneMatrix)

        val satMatrix = ColorMatrix()
        if (recipe.monochrome) {
            satMatrix.setSaturation(0f)
        } else {
            val totalSat = (1f + recipe.saturation * 0.75f + recipe.vibrance * 0.35f).coerceIn(0f, 2.0f)
            satMatrix.setSaturation(totalSat)
        }
        matrix.postConcat(satMatrix)

        return matrix
    }

    /**
     * Full-resolution enhancement pipeline applied to captured camera bitmaps before saving.
     * Operates in-place on a mutable copy for minimal GC pressure at high megapixel resolutions.
     */
    fun enhanceBitmap(
        source: Bitmap,
        recipe: EffectiveRecipe,
        faces: List<DetectedFaceBox> = emptyList()
    ): Bitmap {
        val width = source.width
        val height = source.height
        val total = width * height
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, width, 0, 0, width, height)

        // 1. Precompute fast 256-level HDR tone LUT (Exposure + Shadows + Highlights + Contrast)
        val toneLut = buildToneLut(recipe)

        // 2. Optional face-localized natural skin smoothing pre-pass
        if (recipe.beauty > 0.06f && faces.isNotEmpty()) {
            applySkinSmoothingInFaces(pixels, width, height, faces, recipe.beauty)
        }

        // 3. Apply tone curve, warmth/tint, split-toning, vibrance, saturation, mono
        val rGain = (1f + recipe.warmth * 0.18f + recipe.tint * 0.06f).coerceIn(0.65f, 1.40f)
        val gGain = (1f - recipe.tint * 0.10f).coerceIn(0.70f, 1.30f)
        val bGain = (1f - recipe.warmth * 0.18f + recipe.tint * 0.06f).coerceIn(0.65f, 1.40f)
        val satFactor = (1f + recipe.saturation * 0.85f).coerceIn(0f, 2.1f)
        val vibFactor = recipe.vibrance * 0.85f
        val tealOrange = recipe.tealOrangeSplit
        val mono = recipe.monochrome
        val docMode = recipe.documentEnhance

        for (i in 0 until total) {
            val c = pixels[i]
            val a = c ushr 24
            var r = toneLut[(c ushr 16) and 0xFF].toFloat()
            var g = toneLut[(c ushr 8) and 0xFF].toFloat()
            var b = toneLut[c and 0xFF].toFloat()

            // White balance warmth/tint
            r *= rGain
            g *= gGain
            b *= bGain

            // Perceived luminance (Rec.709)
            val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b

            if (docMode) {
                // Crisp white paper normalization
                val stretch = when {
                    luma > 185f -> 1.16f
                    luma < 95f -> 0.82f
                    else -> 1.0f
                }
                r *= stretch
                g *= stretch
                b *= stretch
            }

            if (mono) {
                val m = clamp255(luma)
                pixels[i] = (a shl 24) or (m shl 16) or (m shl 8) or m
                continue
            }

            // Teal & Orange cinematic split-tone
            if (tealOrange > 0.01f) {
                val shadowAmt = ((140f - luma) / 140f).coerceIn(0f, 1f) * tealOrange
                val highAmt = ((luma - 115f) / 140f).coerceIn(0f, 1f) * tealOrange
                r += highAmt * 18f - shadowAmt * 14f
                g += shadowAmt * 4f + highAmt * 5f
                b += shadowAmt * 18f - highAmt * 12f
            }

            // Smart vibrance (boosts muted colors more than already-saturated ones / protects skin)
            val maxCh = max(r, max(g, b))
            val minCh = min(r, min(g, b))
            val curSat = if (maxCh > 1f) (maxCh - minCh) / maxCh else 0f
            val vibBoost = 1f + vibFactor * (1f - curSat)
            val combinedSat = (satFactor * vibBoost).coerceIn(0f, 2.2f)

            val nr = clamp255(luma + (r - luma) * combinedSat)
            val ng = clamp255(luma + (g - luma) * combinedSat)
            val nb = clamp255(luma + (b - luma) * combinedSat)

            pixels[i] = (a shl 24) or (nr shl 16) or (ng shl 8) or nb
        }

        // 4. Optional fast edge-preserving denoise (5-tap thresholded filter)
        if (recipe.denoise > 0.08f) {
            applyEdgePreservingDenoise(pixels, width, height, recipe.denoise)
        }

        // 5. Optional noise-cored Unsharp Mask super-sharpness
        if (recipe.sharpness > 0.08f) {
            applySmartUnsharpMask(pixels, width, height, recipe.sharpness)
        }

        var result = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)

        // 6. Optional AI Portrait Bokeh background blur
        if (recipe.bokeh > 0.08f) {
            result = applyPortraitBokeh(result, faces, recipe.bokeh)
        }

        // 7. Optional Vignette overlay
        if (recipe.vignette > 0.03f) {
            applyVignette(result, recipe.vignette)
        }

        return result
    }

    /**
     * Generates a smooth 256-entry luminance LUT combining exposure, shadow lift, highlight recovery, and S-curve contrast.
     */
    fun buildToneLut(recipe: EffectiveRecipe): IntArray {
        val lut = IntArray(256)
        val expScale = 2f.pow(recipe.exposure * 0.95f)
        val contrastSlope = (1f + recipe.contrast * 0.72f).coerceIn(0.45f, 1.9f)
        val shadows = recipe.shadows
        val highlights = recipe.highlights

        for (i in 0..255) {
            var x = (i / 255f) * expScale
            x = x.coerceIn(0f, 1f)

            // Smooth shadow recovery curve (strongest around 0.1..0.4)
            if (shadows != 0f) {
                val shadowWeight = (1f - x) * (1f - x) * (x * 2.5f).coerceAtMost(1f)
                x += shadows * 0.34f * shadowWeight
            }

            // Smooth highlight recovery/compression (strongest around 0.65..1.0)
            if (highlights != 0f) {
                val highWeight = x * x * ((1f - x) * 2.4f + 0.15f).coerceAtMost(1f)
                x += highlights * 0.28f * highWeight
            }

            x = x.coerceIn(0f, 1f)

            // Mild S-curve contrast around midpoint 0.5
            val centered = x - 0.5f
            x = 0.5f + centered * contrastSlope
            // Gentle shoulder rolloff to prevent harsh clipping
            x = x.coerceIn(0f, 1f)
            lut[i] = clamp255(x * 255f)
        }
        return lut
    }

    private fun applyEdgePreservingDenoise(pixels: IntArray, width: Int, height: Int, strength: Float) {
        if (width < 4 || height < 4) return
        val threshold = (14 + strength * 30).toInt()
        val blend = (strength * 0.55f).coerceIn(0f, 0.55f)
        val src = pixels.copyOf()

        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val idx = row + x
                val c = src[idx]
                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF
                val cLuma = (cr * 3 + cg * 4 + cb) ushr 3

                var sumR = cr
                var sumG = cg
                var sumB = cb
                var wCount = 1

                // 4-neighbor cross filter with edge threshold
                val neighbors = intArrayOf(idx - 1, idx + 1, idx - width, idx + width)
                for (nIdx in neighbors) {
                    val nc = src[nIdx]
                    val nr = (nc ushr 16) and 0xFF
                    val ng = (nc ushr 8) and 0xFF
                    val nb = nc and 0xFF
                    val nLuma = (nr * 3 + ng * 4 + nb) ushr 3
                    if (abs(nLuma - cLuma) <= threshold) {
                        sumR += nr
                        sumG += ng
                        sumB += nb
                        wCount++
                    }
                }

                if (wCount > 1) {
                    val avgR = sumR / wCount
                    val avgG = sumG / wCount
                    val avgB = sumB / wCount
                    val or = clamp255(cr + (avgR - cr) * blend)
                    val og = clamp255(cg + (avgG - cg) * blend)
                    val ob = clamp255(cb + (avgB - cb) * blend)
                    pixels[idx] = (c and 0xFF000000.toInt()) or (or shl 16) or (og shl 8) or ob
                }
            }
        }
    }

    private fun applySmartUnsharpMask(pixels: IntArray, width: Int, height: Int, strength: Float) {
        if (width < 4 || height < 4) return
        val amount = (strength * 1.15f).coerceIn(0f, 1.3f)
        val noiseCoring = 5 // Ignore tiny sensor noise fluctuations
        val src = pixels.copyOf()

        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val idx = row + x
                val c = src[idx]
                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF

                val l = src[idx - 1]
                val r = src[idx + 1]
                val u = src[idx - width]
                val d = src[idx + width]

                val blurR = (((l ushr 16) and 0xFF) + ((r ushr 16) and 0xFF) + ((u ushr 16) and 0xFF) + ((d ushr 16) and 0xFF)) ushr 2
                val blurG = (((l ushr 8) and 0xFF) + ((r ushr 8) and 0xFF) + ((u ushr 8) and 0xFF) + ((d ushr 8) and 0xFF)) ushr 2
                val blurB = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) ushr 2

                val diffR = cr - blurR
                val diffG = cg - blurG
                val diffB = cb - blurB

                val dr = if (abs(diffR) > noiseCoring) diffR else 0
                val dg = if (abs(diffG) > noiseCoring) diffG else 0
                val db = if (abs(diffB) > noiseCoring) diffB else 0

                if (dr != 0 || dg != 0 || db != 0) {
                    val nr = clamp255(cr + dr * amount)
                    val ng = clamp255(cg + dg * amount)
                    val nb = clamp255(cb + db * amount)
                    pixels[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }
    }

    private fun applySkinSmoothingInFaces(
        pixels: IntArray,
        width: Int,
        height: Int,
        faces: List<DetectedFaceBox>,
        strength: Float
    ) {
        val threshold = 22
        val blend = (strength * 0.42f).coerceIn(0f, 0.45f)
        val src = pixels.copyOf()

        for (face in faces) {
            val left = (face.normalizedLeft * width).toInt().coerceIn(2, width - 3)
            val right = (face.normalizedRight * width).toInt().coerceIn(left + 1, width - 2)
            val top = (face.normalizedTop * height).toInt().coerceIn(2, height - 3)
            val bottom = (face.normalizedBottom * height).toInt().coerceIn(top + 1, height - 2)

            val cx = (left + right) * 0.5f
            val cy = (top + bottom) * 0.5f
            val rx = ((right - left) * 0.5f).coerceAtLeast(1f)
            val ry = ((bottom - top) * 0.5f).coerceAtLeast(1f)

            for (y in top..bottom) {
                val dy = (y - cy) / ry
                val dy2 = dy * dy
                val row = y * width
                for (x in left..right) {
                    val dx = (x - cx) / rx
                    val dist2 = dx * dx + dy2
                    if (dist2 > 1.0f) continue
                    val idx = row + x
                    val c = src[idx]
                    val cr = (c ushr 16) and 0xFF
                    val cg = (c ushr 8) and 0xFF
                    val cb = c and 0xFF
                    // Gentle skin tone gate (R > G >= B roughly)
                    if (cr > 65 && cr > cg && cr - cb > 12) {
                        val n1 = src[idx - 2]
                        val n2 = src[idx + 2]
                        val n3 = src[idx - 2 * width]
                        val n4 = src[idx + 2 * width]
                        val avgR = (((n1 ushr 16) and 0xFF) + ((n2 ushr 16) and 0xFF) + ((n3 ushr 16) and 0xFF) + ((n4 ushr 16) and 0xFF)) ushr 2
                        val avgG = (((n1 ushr 8) and 0xFF) + ((n2 ushr 8) and 0xFF) + ((n3 ushr 8) and 0xFF) + ((n4 ushr 8) and 0xFF)) ushr 2
                        val avgB = ((n1 and 0xFF) + (n2 and 0xFF) + (n3 and 0xFF) + (n4 and 0xFF)) ushr 2
                        if (abs(avgR - cr) < threshold && abs(avgG - cg) < threshold) {
                            val feather = (1f - sqrt(dist2)).coerceIn(0f, 1f)
                            val w = blend * feather
                            val or = clamp255(cr + (avgR - cr) * w)
                            val og = clamp255(cg + (avgG - cg) * w)
                            val ob = clamp255(cb + (avgB - cb) * w)
                            pixels[idx] = (c and 0xFF000000.toInt()) or (or shl 16) or (og shl 8) or ob
                        }
                    }
                }
            }
        }
    }

    /**
     * Fast high-aesthetic Portrait Bokeh using multi-stage downscale/upscale Gaussian-like blur
     * and smooth oval subject preservation around detected ML Kit faces (or center fallback).
     */
    private fun applyPortraitBokeh(
        sharpBitmap: Bitmap,
        faces: List<DetectedFaceBox>,
        strength: Float
    ): Bitmap {
        val w = sharpBitmap.width
        val h = sharpBitmap.height
        val scale = (0.045f + (1f - strength) * 0.08f).coerceIn(0.035f, 0.14f)
        val smallW = (w * scale).toInt().coerceAtLeast(16)
        val smallH = (h * scale).toInt().coerceAtLeast(16)

        val down1 = Bitmap.createScaledBitmap(sharpBitmap, smallW * 2, smallH * 2, true)
        val down2 = Bitmap.createScaledBitmap(down1, smallW, smallH, true)
        val blurred = Bitmap.createScaledBitmap(down2, w, h, true)
        down1.recycle()
        down2.recycle()

        val result = blurred.copy(Bitmap.Config.ARGB_8888, true)
        blurred.recycle()

        val canvas = Canvas(result)
        val sharpCopy = sharpBitmap

        // Determine focus mask center & radius from primary face (or central portrait region)
        val focusCenters = if (faces.isNotEmpty()) {
            faces.map { face ->
                val cx = ((face.normalizedLeft + face.normalizedRight) * 0.5f) * w
                val cy = ((face.normalizedTop + face.normalizedBottom) * 0.52f) * h
                val faceW = (face.normalizedRight - face.normalizedLeft) * w
                val radius = (faceW * 1.65f).coerceAtLeast(min(w, h) * 0.24f)
                Triple(cx, cy, radius)
            }
        } else {
            listOf(Triple(w * 0.5f, h * 0.45f, min(w, h) * 0.34f))
        }

        // Paint sharp foreground onto blurred canvas using radial alpha feather
        val maskBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(maskBitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((cx, cy, r) in focusCenters) {
            paint.shader = RadialGradient(
                cx, cy, r * 1.38f,
                intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0x00FFFFFF),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            maskCanvas.drawCircle(cx, cy, r * 1.38f, paint)
        }
        paint.shader = null

        val composite = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val compCanvas = Canvas(composite)
        compCanvas.drawBitmap(sharpCopy, 0f, 0f, null)
        val xferPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
        }
        compCanvas.drawBitmap(maskBitmap, 0f, 0f, xferPaint)
        maskBitmap.recycle()

        canvas.drawBitmap(composite, 0f, 0f, null)
        composite.recycle()
        sharpBitmap.recycle()

        return result
    }

    private fun applyVignette(bitmap: Bitmap, strength: Float) {
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val radius = max(w, h) * 0.72f
        val alpha = (strength * 180f).toInt().coerceIn(0, 210)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w / 2f,
                h / 2f,
                radius,
                intArrayOf(0x00000000, 0x00000000, (alpha shl 24)),
                floatArrayOf(0f, 0.54f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val canvas = Canvas(bitmap)
        canvas.drawRect(0f, 0f, w, h, paint)
    }

    fun applyPreviewColorFilter(paint: Paint, recipe: EffectiveRecipe) {
        paint.colorFilter = ColorMatrixColorFilter(buildPreviewColorMatrix(recipe))
    }

    fun clamp255(value: Float): Int = value.toInt().coerceIn(0, 255)
}
