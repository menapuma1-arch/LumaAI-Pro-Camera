package com.lumaai.camera

import com.lumaai.camera.ai.SceneDecisionEngine
import com.lumaai.camera.ai.SceneFrameMetrics
import com.lumaai.camera.data.AiAnalysisState
import com.lumaai.camera.data.CameraMode
import com.lumaai.camera.data.EnhancementSettings
import com.lumaai.camera.data.SceneType
import com.lumaai.camera.processing.ImageEnhancer
import com.lumaai.camera.processing.MultiFrameMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LumaEngineTest {

    @Test
    fun sceneEngine_detectsNightSceneAndBoostsDenoise() {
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
        assertTrue(res.denoise >= 0.6f)
        assertTrue(res.shadowLift >= 0.35f)
    }

    @Test
    fun sceneEngine_detectsPortraitWhenFacePresent() {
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
    fun sceneEngine_detectsDocumentAndRaisesSharpness() {
        val res = SceneDecisionEngine.evaluate(
            SceneFrameMetrics(
                avgLuminance = 0.68f,
                dynamicRange = 0.72f,
                shadowClipRatio = 0.02f,
                highlightClipRatio = 0.05f,
                colorCastWarmth = 0.0f,
                sharpnessScore = 0.50f,
                faceCount = 0,
                labels = listOf("Paper", "Text")
            )
        )
        assertEquals(SceneType.DOCUMENT, res.sceneType)
        assertTrue(res.sharpness >= 0.6f)
    }

    @Test
    fun toneLut_shadowRecoveryLiftsDarkValuesWithoutClippingWhite() {
        val neutralRecipe = ImageEnhancer.resolveRecipe(
            mode = CameraMode.AI_AUTO,
            settings = EnhancementSettings(aiAutoEnabled = false, autoHdr = 0f),
            aiState = AiAnalysisState()
        )
        val hdrRecipe = ImageEnhancer.resolveRecipe(
            mode = CameraMode.AI_AUTO,
            settings = EnhancementSettings(aiAutoEnabled = false, autoHdr = 0.9f, shadows = 0.4f),
            aiState = AiAnalysisState()
        )
        val neutralLut = ImageEnhancer.buildToneLut(neutralRecipe)
        val hdrLut = ImageEnhancer.buildToneLut(hdrRecipe)

        assertTrue("Shadow value should be lifted", hdrLut[48] > neutralLut[48])
        assertEquals(255, neutralLut[255])
        assertTrue(hdrLut[255] in 200..255)
    }

    @Test
    fun multiFrameMerger_reducesNoiseAndRejectsMotionGhost() {
        val base = intArrayOf(
            (0xFF shl 24) or (100 shl 16) or (100 shl 8) or 100,
            (0xFF shl 24) or (50 shl 16) or (50 shl 8) or 50
        )
        val frame2 = intArrayOf(
            (0xFF shl 24) or (110 shl 16) or (110 shl 8) or 110, // small noise delta -> averaged
            (0xFF shl 24) or (240 shl 16) or (240 shl 8) or 240  // large motion ghost -> rejected
        )
        val merged = MultiFrameMerger.mergeArgbArrays(listOf(base, frame2), ghostThreshold = 42)
        val r0 = (merged[0] ushr 16) and 0xFF
        val r1 = (merged[1] ushr 16) and 0xFF
        assertTrue("Noise pixel should be averaged between 100 and 110, got $r0", r0 in 103..107)
        assertEquals("Motion ghost pixel should stay at anchor 50", 50, r1)
    }
}
