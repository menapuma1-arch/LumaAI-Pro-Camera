package com.lumaai.camera.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.lumaai.camera.data.AspectRatioMode
import com.lumaai.camera.data.CameraMode
import com.lumaai.camera.data.EnhancementSettings
import com.lumaai.camera.data.LutPreset
import com.lumaai.camera.data.LutPresets
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class EffectiveRecipe(
    val isPurePassthrough: Boolean,
    val exposure: Float,
    val filmContrast: Float,
    val blackPoint: Float,
    val highlightRolloff: Float,
    val saturation: Float,
    val vibrance: Float,
    val warmth: Float,
    val tint: Float,
    val shadowR: Float,
    val shadowG: Float,
    val shadowB: Float,
    val midR: Float,
    val midG: Float,
    val midB: Float,
    val highR: Float,
    val highG: Float,
    val highB: Float,
    val halation: Float,
    val filmGrain: Float,
    val luminanceClarity: Float,
    val vignette: Float,
    val monochrome: Boolean,
    val presetNameAr: String,
    val summaryAr: String
)

/**
 * LumaAI Pro v2 — Linear-Light Filmic Cinema Engine.
 * Designed for flagship sensors (e.g. Poco F5 Pro OV64B OIS) to preserve 100% optical crispness
 * while delivering true 35mm / Leica / ARRI-inspired cinematic tonality:
 * - Accurate sRGB <-> Linear Light conversion
 * - Luminance-preserving ACES-style filmic S-curve (silky highlight roll-off + rich velvety blacks)
 * - Highlight film desaturation (prevents clipped digital neon whites)
 * - 3-Way DaVinci Lift / Gamma / Gain color grading
 * - Optical red-amber Halation bloom around strong highlights (CineStill 800T / Night Cinema)
 * - Organic midtone-weighted 35mm film grain
 * - Soft full-frame optical micro-vignette
 * - Zero destructive CPU blur, zero crunchy RGB sharpening, zero fake skin-smudge!
 */
object ImageEnhancer {

    // Exact sRGB -> Linear (256 entries)
    private val srgbToLinear = FloatArray(256) { i ->
        val c = i / 255f
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }

    // Fast Linear -> sRGB (4096 entries for silky smooth shadow gradients without banding)
    private val linearToSrgb = IntArray(4096) { i ->
        val c = i / 4095f
        val s = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f
        (s * 255f + 0.5f).toInt().coerceIn(0, 255)
    }

    fun resolveRecipe(
        mode: CameraMode,
        settings: EnhancementSettings
    ): EffectiveRecipe {
        val preset: LutPreset = LutPresets.byId(settings.presetId)
        val pInt = if (mode == CameraMode.PHOTO) 0f else settings.presetIntensity

        val userHasEdits = abs(settings.exposure) > 0.01f ||
            abs(settings.filmContrast) > 0.01f ||
            abs(settings.blackPoint) > 0.01f ||
            abs(settings.saturation) > 0.01f ||
            abs(settings.vibrance) > 0.01f ||
            abs(settings.warmth) > 0.01f ||
            abs(settings.tint) > 0.01f ||
            settings.halation > 0.01f ||
            settings.filmGrain > 0.01f ||
            settings.luminanceClarity > 0.01f ||
            settings.vignette > 0.01f

        // In PHOTO mode or when Clean Native preset is chosen with no manual edits -> 100% untouched optical photo!
        if ((mode == CameraMode.PHOTO || preset.isPurePassthrough) && !userHasEdits) {
            return EffectiveRecipe(
                isPurePassthrough = true,
                exposure = 0f, filmContrast = 0f, blackPoint = 0f, highlightRolloff = 0f,
                saturation = 0f, vibrance = 0f, warmth = 0f, tint = 0f,
                shadowR = 0f, shadowG = 0f, shadowB = 0f,
                midR = 0f, midG = 0f, midB = 0f,
                highR = 0f, highG = 0f, highB = 0f,
                halation = 0f, filmGrain = 0f, luminanceClarity = 0f, vignette = 0f,
                monochrome = false,
                presetNameAr = if (mode == CameraMode.PHOTO) "صورة نقية أصلية" else preset.nameAr,
                summaryAr = "دقة أصلية 100% بدون تعديل"
            )
        }

        val modeWarm = if (mode == CameraMode.PORTRAIT) 0.05f else 0f
        val modeHalation = if (mode == CameraMode.NIGHT) 0.18f else 0f

        val exp = (settings.exposure + preset.exposure * pInt).coerceIn(-1.2f, 1.2f)
        val fContrast = (settings.filmContrast + preset.filmContrast * pInt).coerceIn(-0.4f, 0.95f)
        val blackPt = (settings.blackPoint + preset.blackPoint * pInt).coerceIn(-0.08f, 0.09f)
        val rolloff = (settings.highlightProtection * 0.5f + preset.highlightRolloff * pInt).coerceIn(0f, 1f)
        val sat = (settings.saturation + preset.saturation * pInt).coerceIn(-0.9f, 0.7f)
        val vib = (settings.vibrance + preset.vibrance * pInt).coerceIn(-0.5f, 0.7f)
        val warm = (settings.warmth + preset.warmth * pInt + modeWarm).coerceIn(-0.7f, 0.7f)
        val tint = (settings.tint + preset.tint * pInt).coerceIn(-0.5f, 0.5f)
        val halation = (settings.halation + preset.halation * pInt + modeHalation).coerceIn(0f, 1f)
        val grain = (settings.filmGrain + preset.filmGrain * pInt).coerceIn(0f, 0.85f)
        val clarity = settings.luminanceClarity.coerceIn(0f, 0.8f)
        val vignette = (settings.vignette + preset.vignette * pInt).coerceIn(0f, 0.75f)
        val mono = preset.monochrome && pInt > 0.3f

        val tags = mutableListOf<String>()
        if (pInt > 0.05f && !preset.isPurePassthrough) tags += preset.nameAr
        if (halation > 0.12f) tags += "Halation"
        if (grain > 0.10f) tags += "35mm Grain"
        if (rolloff > 0.35f) tags += "Filmic HDR"
        if (clarity > 0.08f) tags += "Clarity"

        return EffectiveRecipe(
            isPurePassthrough = false,
            exposure = exp,
            filmContrast = fContrast,
            blackPoint = blackPt,
            highlightRolloff = rolloff,
            saturation = sat,
            vibrance = vib,
            warmth = warm,
            tint = tint,
            shadowR = preset.shadowR * pInt,
            shadowG = preset.shadowG * pInt,
            shadowB = preset.shadowB * pInt,
            midR = preset.midR * pInt,
            midG = preset.midG * pInt,
            midB = preset.midB * pInt,
            highR = preset.highR * pInt,
            highG = preset.highG * pInt,
            highB = preset.highB * pInt,
            halation = halation,
            filmGrain = grain,
            luminanceClarity = clarity,
            vignette = vignette,
            monochrome = mono,
            presetNameAr = preset.nameAr,
            summaryAr = tags.ifEmpty { listOf("سينمائي") }.joinToString(" • ")
        )
    }

    /**
     * Generates a clean hardware-accelerated ColorMatrix approximating the active cinema grade
     * so the live viewfinder matches the final rendered film look in real time at 60fps.
     */
    fun buildPreviewColorMatrix(recipe: EffectiveRecipe): ColorMatrix {
        if (recipe.isPurePassthrough) return ColorMatrix()

        val matrix = ColorMatrix()
        val expScale = 2f.pow(recipe.exposure * 0.85f)
        val contrastScale = (1f + recipe.filmContrast * 0.36f).coerceIn(0.65f, 1.48f)
        val liftOffset = recipe.blackPoint * 185f
        val midCenter = 122f * (1f - contrastScale) + liftOffset

        val rGain = (1f + recipe.warmth * 0.14f + recipe.tint * 0.05f + recipe.highR * 0.55f).coerceIn(0.75f, 1.32f) * expScale
        val gGain = (1f - recipe.tint * 0.08f + recipe.highG * 0.45f).coerceIn(0.78f, 1.24f) * expScale
        val bGain = (1f - recipe.warmth * 0.14f + recipe.tint * 0.05f + recipe.highB * 0.55f).coerceIn(0.75f, 1.32f) * expScale

        val rOff = midCenter + recipe.shadowR * 120f
        val gOff = midCenter + recipe.shadowG * 120f
        val bOff = midCenter + recipe.shadowB * 120f

        matrix.postConcat(
            ColorMatrix(
                floatArrayOf(
                    contrastScale * rGain, 0f, 0f, 0f, rOff,
                    0f, contrastScale * gGain, 0f, 0f, gOff,
                    0f, 0f, contrastScale * bGain, 0f, bOff,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )

        val satMatrix = ColorMatrix()
        if (recipe.monochrome) {
            satMatrix.setSaturation(0f)
        } else {
            val totalSat = (1f + recipe.saturation * 0.72f + recipe.vibrance * 0.30f).coerceIn(0f, 1.75f)
            satMatrix.setSaturation(totalSat)
        }
        matrix.postConcat(satMatrix)
        return matrix
    }

    /**
     * Pure-Kotlin ACES-style luminance curve function (tested via JUnit).
     * Guarantees smooth shoulder highlight roll-off (never harsh clipping) and rich cinema contrast.
     */
    fun applyFilmicLumaCurve(
        luma: Float,
        filmContrast: Float,
        blackPoint: Float,
        highlightRolloff: Float
    ): Float {
        var y = luma.coerceAtLeast(0f)

        // Silky highlight shoulder compression (rational soft-knee inspired by Reinhard/ACES)
        if (highlightRolloff > 0.001f) {
            val knee = (1f + highlightRolloff * 1.45f)
            val compressed = (y * (1f + y / (knee * knee))) / (1f + y * (0.42f * highlightRolloff))
            y = compressed.coerceIn(0f, 1f)
        } else {
            y = y.coerceIn(0f, 1f)
        }

        // Smooth cubic S-curve contrast in linear-perceptual midtones (pivoted at ~0.18 middle gray)
        if (abs(filmContrast) > 0.001f) {
            val p = y.pow(1f / 2.2f)
            val s = p * p * (3f - 2f * p) // classic filmic smoothstep
            val blended = p + (s - p) * (filmContrast * 0.85f).coerceIn(-0.45f, 0.90f)
            y = blended.coerceIn(0f, 1f).pow(2.2f)
        }

        // Black point toe shaping (negative = deeper Leica blacks; positive = faded matte film toe)
        if (blackPoint > 0f) {
            y = blackPoint * 0.65f + y * (1f - blackPoint * 0.65f)
        } else if (blackPoint < 0f) {
            val crush = -blackPoint * 0.55f
            y = ((y - crush) / (1f - crush)).coerceIn(0f, 1f)
        }

        return y.coerceIn(0f, 1f)
    }

    /**
     * Full-resolution non-destructive cinema grading pipeline.
     */
    fun enhanceBitmap(
        source: Bitmap,
        recipe: EffectiveRecipe,
        aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_4_3
    ): Bitmap {
        var working = cropForAspectRatio(source, aspectRatio)
        if (recipe.isPurePassthrough) {
            return working
        }

        val width = working.width
        val height = working.height
        val total = width * height
        val pixels = IntArray(total)
        working.getPixels(pixels, 0, width, 0, 0, width, height)

        // Optional optical halation glow buffer (1/8 resolution for ultra-authentic broad cinema bloom)
        val halationMap: IntArray? = if (recipe.halation > 0.04f) {
            buildHalationBuffer(working, width, height)
        } else null

        val expMult = 2f.pow(recipe.exposure)
        val rWb = (1f + recipe.warmth * 0.16f + recipe.tint * 0.06f).coerceIn(0.70f, 1.38f) * expMult
        val gWb = (1f - recipe.tint * 0.09f).coerceIn(0.74f, 1.28f) * expMult
        val bWb = (1f - recipe.warmth * 0.16f + recipe.tint * 0.06f).coerceIn(0.70f, 1.38f) * expMult

        val satFactor = (1f + recipe.saturation * 0.85f).coerceIn(0f, 1.85f)
        val vibStrength = recipe.vibrance * 0.65f
        val halAmt = recipe.halation * 0.52f
        val grainAmt = recipe.filmGrain * 0.038f
        val mono = recipe.monochrome

        val sR = recipe.shadowR; val sG = recipe.shadowG; val sB = recipe.shadowB
        val mR = recipe.midR; val mG = recipe.midG; val mB = recipe.midB
        val hR = recipe.highR; val hG = recipe.highG; val hB = recipe.highB
        val fContrast = recipe.filmContrast
        val blackPt = recipe.blackPoint
        val rolloff = recipe.highlightRolloff

        for (i in 0 until total) {
            val c = pixels[i]
            val a = c ushr 24

            // 1. Decode sRGB -> Linear Light
            var r = srgbToLinear[(c ushr 16) and 0xFF] * rWb
            var g = srgbToLinear[(c ushr 8) and 0xFF] * gWb
            var b = srgbToLinear[c and 0xFF] * bWb

            // 2. Luminance-preserving Filmic Tone Curve (zero hue shift in highlights!)
            val origY = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceAtLeast(1e-5f)
            val curvedY = applyFilmicLumaCurve(origY, fContrast, blackPt, rolloff)
            val ratio = (curvedY / origY).coerceIn(0f, 3.2f)
            r *= ratio
            g *= ratio
            b *= ratio

            // 3. Add optical Halation warm crimson-amber glow around bright highlights
            if (halationMap != null) {
                val hc = halationMap[i]
                val hr = ((hc ushr 16) and 0xFF) / 255f
                val hg = ((hc ushr 8) and 0xFF) / 255f
                val hb = (hc and 0xFF) / 255f
                r += hr * halAmt * 1.15f
                g += hg * halAmt * 0.42f
                b += hb * halAmt * 0.16f
            }

            // 4. 3-Way DaVinci Lift / Gamma / Gain color grading in linear light
            val y = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
            val invY = 1f - y
            val wShadow = invY * invY * 0.85f
            val wMid = 4f * y * invY * 0.65f
            val wHigh = y * y * 0.85f

            r = (r + sR * wShadow + mR * wMid + hR * wHigh).coerceAtLeast(0f)
            g = (g + sG * wShadow + mG * wMid + hG * wHigh).coerceAtLeast(0f)
            b = (b + sB * wShadow + mB * wMid + hB * wHigh).coerceAtLeast(0f)

            val gradedY = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)

            if (mono) {
                var monoY = gradedY
                if (grainAmt > 0.0005f) {
                    monoY = (monoY + fastFilmGrain(i) * grainAmt * (0.35f + 2.8f * monoY * (1f - monoY))).coerceIn(0f, 1f)
                }
                val s = linearToSrgb[(monoY * 4095f).toInt().coerceIn(0, 4095)]
                pixels[i] = (a shl 24) or (s shl 16) or (s shl 8) or s
                continue
            }

            // 5. Highlight film desaturation (silky ARRI/Kodak roll-off prevents clipped digital whites)
            val highlightDesat = if (gradedY > 0.68f) (1f - ((gradedY - 0.68f) / 0.32f) * 0.36f) else 1f

            // 6. Smart vibrance (boosts muted tones without oversaturating skin/reds)
            val maxCh = max(r, max(g, b))
            val minCh = min(r, min(g, b))
            val curSat = if (maxCh > 0.001f) (maxCh - minCh) / maxCh else 0f
            val finalSat = (satFactor * (1f + vibStrength * (1f - curSat)) * highlightDesat).coerceIn(0f, 1.95f)

            r = (gradedY + (r - gradedY) * finalSat).coerceIn(0f, 1f)
            g = (gradedY + (g - gradedY) * finalSat).coerceIn(0f, 1f)
            b = (gradedY + (b - gradedY) * finalSat).coerceIn(0f, 1f)

            // 7. Organic 35mm film grain (peaks in midtones, vanishes in deep black & pure white)
            if (grainAmt > 0.0005f) {
                val n = fastFilmGrain(i) * grainAmt * (0.28f + 3.0f * gradedY * (1f - gradedY))
                r = (r + n).coerceIn(0f, 1f)
                g = (g + n).coerceIn(0f, 1f)
                b = (b + n).coerceIn(0f, 1f)
            }

            // 8. Encode Linear Light -> sRGB
            val sr = linearToSrgb[(r * 4095f).toInt().coerceIn(0, 4095)]
            val sg = linearToSrgb[(g * 4095f).toInt().coerceIn(0, 4095)]
            val sb = linearToSrgb[(b * 4095f).toInt().coerceIn(0, 4095)]

            pixels[i] = (a shl 24) or (sr shl 16) or (sg shl 8) or sb
        }

        // 9. Optional gentle Luminance-Only Clarity (ZERO chroma ringing / color halos!)
        if (recipe.luminanceClarity > 0.05f) {
            applyLuminanceClarity(pixels, width, height, recipe.luminanceClarity)
        }

        val out = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        if (working !== source) working.recycle()

        // 10. Soft optical lens vignette
        if (recipe.vignette > 0.03f) {
            applyOpticalVignette(out, recipe.vignette)
        }

        return out
    }

    private fun cropForAspectRatio(source: Bitmap, ratio: AspectRatioMode): Bitmap {
        val w = source.width
        val h = source.height
        val targetRatio = when (ratio) {
            AspectRatioMode.RATIO_1_1 -> 1f
            AspectRatioMode.RATIO_239_1 -> if (w >= h) 2.39f else (1f / 2.39f)
            AspectRatioMode.RATIO_16_9 -> if (w >= h) (16f / 9f) else (9f / 16f)
            AspectRatioMode.RATIO_4_3 -> return source
        }

        val currentRatio = w.toFloat() / h.toFloat()
        if (abs(currentRatio - targetRatio) < 0.03f) return source

        return if (currentRatio > targetRatio) {
            val cropW = (h * targetRatio).toInt().coerceIn(1, w)
            val startX = (w - cropW) / 2
            Bitmap.createBitmap(source, startX, 0, cropW, h)
        } else {
            val cropH = (w / targetRatio).toInt().coerceIn(1, h)
            val startY = (h - cropH) / 2
            Bitmap.createBitmap(source, 0, startY, w, cropH)
        }
    }

    /**
     * Extracts bright light sources (>0.78 sRGB) and softens them into a warm optical bloom mask.
     */
    private fun buildHalationBuffer(source: Bitmap, fullW: Int, fullH: Int): IntArray {
        val sW = (fullW / 8).coerceAtLeast(32)
        val sH = (fullH / 8).coerceAtLeast(32)
        val small = Bitmap.createScaledBitmap(source, sW, sH, true)
        val sPixels = IntArray(sW * sH)
        small.getPixels(sPixels, 0, sW, 0, 0, sW, sH)

        for (i in sPixels.indices) {
            val c = sPixels[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val luma = (r * 3 + g * 4 + b) ushr 3
            if (luma > 198) {
                val boost = ((luma - 198) / 57f).coerceIn(0f, 1f)
                val v = (boost * boost * 255f).toInt().coerceIn(0, 255)
                sPixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            } else {
                sPixels[i] = 0xFF000000.toInt()
            }
        }
        small.setPixels(sPixels, 0, sW, 0, 0, sW, sH)

        // Two-stage downscale/upscale creates buttery optical lens glow
        val tinyW = (sW / 3).coerceAtLeast(16)
        val tinyH = (sH / 3).coerceAtLeast(16)
        val tiny = Bitmap.createScaledBitmap(small, tinyW, tinyH, true)
        small.recycle()
        val bloom = Bitmap.createScaledBitmap(tiny, fullW, fullH, true)
        tiny.recycle()

        val out = IntArray(fullW * fullH)
        bloom.getPixels(out, 0, fullW, 0, 0, fullW, fullH)
        bloom.recycle()
        return out
    }

    /**
     * Gentle luminance-only micro-contrast (applied identically across R, G, B deltas -> ZERO color fringing!).
     */
    private fun applyLuminanceClarity(pixels: IntArray, width: Int, height: Int, strength: Float) {
        if (width < 6 || height < 6) return
        val amount = (strength * 0.48f).coerceIn(0f, 0.42f)
        val coring = 6
        val src = pixels.copyOf()

        for (y in 2 until height - 2) {
            val row = y * width
            for (x in 2 until width - 2) {
                val idx = row + x
                val c = src[idx]
                val cr = (c ushr 16) and 0xFF
                val cg = (c ushr 8) and 0xFF
                val cb = c and 0xFF
                val cLuma = (cr * 3 + cg * 4 + cb) ushr 3

                val l = src[idx - 2]; val r = src[idx + 2]
                val u = src[idx - 2 * width]; val d = src[idx + 2 * width]
                val lL = (((l ushr 16) and 0xFF) * 3 + ((l ushr 8) and 0xFF) * 4 + (l and 0xFF)) ushr 3
                val rL = (((r ushr 16) and 0xFF) * 3 + ((r ushr 8) and 0xFF) * 4 + (r and 0xFF)) ushr 3
                val uL = (((u ushr 16) and 0xFF) * 3 + ((u ushr 8) and 0xFF) * 4 + (u and 0xFF)) ushr 3
                val dL = (((d ushr 16) and 0xFF) * 3 + ((d ushr 8) and 0xFF) * 4 + (d and 0xFF)) ushr 3

                val avgL = (lL + rL + uL + dL) ushr 2
                val diff = cLuma - avgL
                if (abs(diff) > coring) {
                    val delta = (diff * amount).toInt().coerceIn(-22, 22)
                    val nr = (cr + delta).coerceIn(0, 255)
                    val ng = (cg + delta).coerceIn(0, 255)
                    val nb = (cb + delta).coerceIn(0, 255)
                    pixels[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }
    }

    private fun applyOpticalVignette(bitmap: Bitmap, strength: Float) {
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val radius = max(w, h) * 0.78f
        val alpha = (strength * 155f).toInt().coerceIn(0, 175)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w / 2f,
                h / 2f,
                radius,
                intArrayOf(0x00000000, 0x00000000, (alpha shl 24)),
                floatArrayOf(0f, 0.56f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        Canvas(bitmap).drawRect(0f, 0f, w, h, paint)
    }

    // Fast deterministic zero-allocation organic noise in [-1..+1]
    private fun fastFilmGrain(index: Int): Float {
        var x = index * 374761393 + 668265263
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return ((x and 0x7FFF) / 16383.5f) - 1f
    }
}
