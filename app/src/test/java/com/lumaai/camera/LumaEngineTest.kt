package com.lumaai.camera

import com.lumaai.camera.ai.SceneDecisionEngine
import com.lumaai.camera.ai.SceneFrameMetrics
import com.lumaai.camera.data.CameraMode
import com.lumaai.camera.data.EnhancementSettings
import com.lumaai.camera.data.SceneType
import com.lumaai.camera.processing.ImageEnhancer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LumaEngineTest {

    @Test
    fun sceneCoach_recommendsCineStillAtNight() {
        val res = SceneDecisionEngine.evaluate(
            SceneFrameMetrics(
                avgLuminance = 0.11f,
                dynamicRange = 0.45f,
                shadowClipRatio = 0.6f,
                highlightClipRatio = 0.01f,
                colorCastWarmth = 0.1f,
                sharpnessScore = 0.4f,
                faceCount = 0,
                labels = emptyList()
            )
        )
        assertEquals(SceneType.NIGHT, res.sceneType)
        assertTrue(res.tipAr.contains("800T"))
    }

    @Test
    fun sceneCoach_recommendsKodakPortraForPortraits() {
        val res = SceneDecisionEngine.evaluate(
            SceneFrameMetrics(
                avgLuminance = 0.52f,
                dynamicRange = 0.60f,
                shadowClipRatio = 0.05f,
                highlightClipRatio = 0.02f,
                colorCastWarmth = 0.0f,
                sharpnessScore = 0.55f,
                faceCount = 2,
                labels = listOf("Person", "Smile")
            )
        )
        assertEquals(SceneType.PORTRAIT, res.sceneType)
        assertTrue(res.tipAr.contains("2"))
    }

    @Test
    fun photoMode_isPurePassthroughWithoutDestructiveProcessing() {
        val recipe = ImageEnhancer.resolveRecipe(
            mode = CameraMode.PHOTO,
            settings = EnhancementSettings(presetId = "leica_auth")
        )
        assertTrue("PHOTO mode must preserve 100% untouched sensor pixels by default", recipe.isPurePassthrough)
    }

    @Test
    fun cinemaMode_appliesLeicaAuthenticFilmicCurve() {
        val recipe = ImageEnhancer.resolveRecipe(
            mode = CameraMode.CINEMA,
            settings = EnhancementSettings(presetId = "leica_auth", presetIntensity = 0.9f)
        )
        assertFalse(recipe.isPurePassthrough)
        assertTrue(recipe.filmContrast > 0.4f)
        assertTrue(recipe.highlightRolloff > 0.4f)
    }

    @Test
    fun filmicLumaCurve_rollsOffHighlightsSmoothlyAndPreservesMonotonicity() {
        val yLow = ImageEnhancer.applyFilmicLumaCurve(0.15f, filmContrast = 0.5f, blackPoint = -0.02f, highlightRolloff = 0.6f)
        val yMid = ImageEnhancer.applyFilmicLumaCurve(0.50f, filmContrast = 0.5f, blackPoint = -0.02f, highlightRolloff = 0.6f)
        val yHigh = ImageEnhancer.applyFilmicLumaCurve(0.95f, filmContrast = 0.5f, blackPoint = -0.02f, highlightRolloff = 0.6f)
        val yOver = ImageEnhancer.applyFilmicLumaCurve(1.40f, filmContrast = 0.5f, blackPoint = -0.02f, highlightRolloff = 0.6f)

        assertTrue("Curve must be strictly rising: $yLow < $yMid < $yHigh", yLow < yMid && yMid < yHigh)
        assertTrue("Overexposed input must compress gracefully into <= 1.0", yOver in yHigh..1.0f)
        assertTrue("Blacks stay deep and velvety, not washed out gray", yLow < 0.16f)
    }
}
