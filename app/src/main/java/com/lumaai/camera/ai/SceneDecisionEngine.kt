package com.lumaai.camera.ai

import com.lumaai.camera.data.SceneType

data class SceneFrameMetrics(
    val avgLuminance: Float,
    val dynamicRange: Float,
    val shadowClipRatio: Float,
    val highlightClipRatio: Float,
    val colorCastWarmth: Float,
    val sharpnessScore: Float,
    val faceCount: Int,
    val labels: List<String>
)

data class SceneRecommendation(
    val sceneType: SceneType,
    val confidence: Float,
    val tipAr: String,
    val exposureDelta: Float,
    val shadowLift: Float,
    val denoise: Float,
    val sharpness: Float,
    val warmthDelta: Float
)

/**
 * Deterministic, testable AI scene classifier & real-time enhancement parameter advisor.
 * Combines ML Kit semantic labels & face count with physical YUV frame metrics.
 */
object SceneDecisionEngine {

    private val documentKeywords = setOf(
        "paper", "document", "text", "book", "receipt", "handwriting", "newspaper",
        "poster", "screenshot", "whiteboard", "page", "magazine", "letter", "menu"
    )
    private val foodKeywords = setOf(
        "food", "dish", "meal", "cuisine", "dessert", "coffee", "cake", "pizza",
        "burger", "salad", "fruit", "vegetable", "bread", "soup", "drink", "restaurant"
    )
    private val natureKeywords = setOf(
        "sky", "cloud", "tree", "plant", "flower", "mountain", "beach", "sea",
        "ocean", "lake", "river", "forest", "grass", "nature", "landscape", "sunset", "sun"
    )

    fun evaluate(m: SceneFrameMetrics): SceneRecommendation {
        val loweredLabels = m.labels.map { it.lowercase() }

        val hasDocument = loweredLabels.any { lbl -> documentKeywords.any { lbl.contains(it) } }
        val hasFood = loweredLabels.any { lbl -> foodKeywords.any { lbl.contains(it) } }
        val hasNature = loweredLabels.any { lbl -> natureKeywords.any { lbl.contains(it) } }

        // Auto white balance neutralizer nudge (gentle so natural sunsets stay warm)
        val wbNudge = (-m.colorCastWarmth * 0.28f).coerceIn(-0.20f, 0.20f)

        // Priority 1: Extreme night
        if (m.avgLuminance < 0.19f) {
            return SceneRecommendation(
                sceneType = SceneType.NIGHT,
                confidence = ((0.22f - m.avgLuminance) / 0.22f).coerceIn(0.62f, 0.98f),
                tipAr = "مشهد ليلي • تفعيل رفع الظلال وإزالة التشويش (ينصح بتكديس 3 إطارات)",
                exposureDelta = 0.22f,
                shadowLift = 0.42f,
                denoise = 0.68f,
                sharpness = 0.30f,
                warmthDelta = wbNudge * 0.5f
            )
        }

        // Priority 2: Low light
        if (m.avgLuminance < 0.33f) {
            return SceneRecommendation(
                sceneType = SceneType.LOW_LIGHT,
                confidence = 0.82f,
                tipAr = "إضاءة منخفضة • الذكاء يرفع السطوع ويقلل التشويش تلقائياً",
                exposureDelta = 0.12f,
                shadowLift = 0.28f,
                denoise = 0.50f,
                sharpness = 0.36f,
                warmthDelta = wbNudge * 0.7f
            )
        }

        // Priority 3: Detected human face(s)
        if (m.faceCount > 0) {
            val isBacklit = m.shadowClipRatio > 0.12f && m.highlightClipRatio > 0.08f
            val tip = if (isBacklit) {
                "تم رصد ${m.faceCount} وجه بإضاءة خلفية • توازن HDR لبشرة أوضح"
            } else {
                "تم رصد ${m.faceCount} وجه • وضع البورتريه وتوازن لون البشرة الطبيعي"
            }
            return SceneRecommendation(
                sceneType = SceneType.PORTRAIT,
                confidence = 0.94f,
                tipAr = tip,
                exposureDelta = if (isBacklit) 0.10f else 0.04f,
                shadowLift = if (isBacklit) 0.34f else 0.16f,
                denoise = 0.26f,
                sharpness = 0.28f,
                warmthDelta = wbNudge + 0.04f
            )
        }

        // Priority 4: Document / Text
        if (hasDocument) {
            return SceneRecommendation(
                sceneType = SceneType.DOCUMENT,
                confidence = 0.88f,
                tipAr = "تم رصد نص أو مستند • زيادة الحدة والتباين لقراءة أوضح",
                exposureDelta = 0.08f,
                shadowLift = 0.12f,
                denoise = 0.22f,
                sharpness = 0.65f,
                warmthDelta = wbNudge
            )
        }

        // Priority 5: Backlit / High Dynamic Range
        if (m.shadowClipRatio > 0.10f && m.highlightClipRatio > 0.07f) {
            return SceneRecommendation(
                sceneType = SceneType.BACKLIT_HDR,
                confidence = 0.86f,
                tipAr = "إضاءة خلفية قوية • تفعيل HDR الذكي لاستعادة التفاصيل",
                exposureDelta = 0.02f,
                shadowLift = 0.38f,
                denoise = 0.24f,
                sharpness = 0.38f,
                warmthDelta = wbNudge
            )
        }

        // Priority 6: Food
        if (hasFood) {
            return SceneRecommendation(
                sceneType = SceneType.FOOD,
                confidence = 0.85f,
                tipAr = "تصوير طعام • تعزيز الدفء والألوان والتفاصيل الشهية",
                exposureDelta = 0.05f,
                shadowLift = 0.14f,
                denoise = 0.18f,
                sharpness = 0.44f,
                warmthDelta = 0.10f
            )
        }

        // Priority 7: Nature / Sky
        if (hasNature) {
            return SceneRecommendation(
                sceneType = SceneType.NATURE,
                confidence = 0.84f,
                tipAr = "طبيعة / سماء • تعزيز النطاق الديناميكي والوضوح الحيوي",
                exposureDelta = 0.0f,
                shadowLift = 0.20f,
                denoise = 0.16f,
                sharpness = 0.48f,
                warmthDelta = 0.03f
            )
        }

        // Priority 8: High contrast
        if (m.dynamicRange > 0.82f) {
            return SceneRecommendation(
                sceneType = SceneType.HIGH_CONTRAST,
                confidence = 0.78f,
                tipAr = "تباين عالٍ • موازنة الإضاءة والظلال تلقائياً",
                exposureDelta = 0.0f,
                shadowLift = 0.26f,
                denoise = 0.20f,
                sharpness = 0.38f,
                warmthDelta = wbNudge
            )
        }

        val blurHint = if (m.sharpnessScore < 0.24f) " • ثبّت اليد لحدة أعلى" else ""
        return SceneRecommendation(
            sceneType = SceneType.BALANCED,
            confidence = 0.75f,
            tipAr = "مشهد متوازن • AI يعزز الوضوح والألوان الطبيعية$blurHint",
            exposureDelta = ((0.5f - m.avgLuminance) * 0.18f).coerceIn(-0.08f, 0.08f),
            shadowLift = 0.14f,
            denoise = 0.18f,
            sharpness = if (m.sharpnessScore < 0.28f) 0.50f else 0.36f,
            warmthDelta = wbNudge
        )
    }
}
