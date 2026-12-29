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
 * Non-destructive Cinema AI Coach.
 * Analyzes real-time YUV frame exposure/dynamic-range + ML Kit labels/faces
 * and recommends the ideal film look & metering (never forces destructive CPU blurs!).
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
        val wbNudge = (-m.colorCastWarmth * 0.15f).coerceIn(-0.12f, 0.12f)

        if (m.avgLuminance < 0.19f) {
            return SceneRecommendation(
                sceneType = SceneType.NIGHT,
                confidence = ((0.22f - m.avgLuminance) / 0.22f).coerceIn(0.65f, 0.98f),
                tipAr = "إضاءة ليلية • يُنصح بفيلم «سينما 800T» لتوهج نيون حقيقي",
                exposureDelta = 0f,
                shadowLift = 0f,
                denoise = 0.5f,
                sharpness = 0.25f,
                warmthDelta = wbNudge
            )
        }

        if (m.avgLuminance < 0.33f) {
            return SceneRecommendation(
                sceneType = SceneType.LOW_LIGHT,
                confidence = 0.82f,
                tipAr = "إضاءة خافتة • ثبّت اليد — التثبيت البصري OIS يحفظ الحدة",
                exposureDelta = 0f,
                shadowLift = 0f,
                denoise = 0.35f,
                sharpness = 0.2f,
                warmthDelta = wbNudge
            )
        }

        if (m.faceCount > 0) {
            val isBacklit = m.highlightClipRatio > 0.08f
            val tip = if (isBacklit) {
                "تم رصد ${m.faceCount} وجه بإضاءة خلفية • حماية الإضاءات مفعلة"
            } else {
                "بورتريه (${m.faceCount} وجه) • يُنصح بـ «كوداك 400» لبشرة سينمائية ناعمة"
            }
            return SceneRecommendation(
                sceneType = SceneType.PORTRAIT,
                confidence = 0.94f,
                tipAr = tip,
                exposureDelta = 0f,
                shadowLift = 0f,
                denoise = 0.1f,
                sharpness = 0.15f,
                warmthDelta = wbNudge
            )
        }

        if (hasDocument) {
            return SceneRecommendation(
                sceneType = SceneType.DOCUMENT,
                confidence = 0.88f,
                tipAr = "مستند / نص • وضع «صورة نقية» يعطي أعلى وضوح للحروف",
                exposureDelta = 0f,
                shadowLift = 0f,
                denoise = 0f,
                sharpness = 0.5f,
                warmthDelta = 0f
            )
        }

        if (m.highlightClipRatio > 0.09f) {
            return SceneRecommendation(
                sceneType = SceneType.BACKLIT_HDR,
                confidence = 0.86f,
                tipAr = "إضاءة عالية جداً • اخفض EV قليلاً لحفظ تفاصيل السماء",
                exposureDelta = -0.3f,
                shadowLift = 0f,
                denoise = 0f,
                sharpness = 0.2f,
                warmthDelta = wbNudge
            )
        }

        if (hasFood) {
            return SceneRecommendation(
                sceneType = SceneType.FOOD,
                confidence = 0.85f,
                tipAr = "مشهد طعام • جرب «لايكا حيوي» أو «ذهبي غروب» لدفء شهي",
                exposureDelta = 0f,
                shadowLift = 0f,
                denoise = 0f,
                sharpness = 0.2f,
                warmthDelta = 0.05f
            )
        }

        if (hasNature) {
            return SceneRecommendation(
                sceneType = SceneType.NATURE,
                confidence = 0.84f,
                tipAr = "طبيعة / سماء • جرب نسبة 2.39:1 مع «فوجي إيترنا»",
                exposureDelta = 0f,
                shadowLift = 0f,
                denoise = 0f,
                sharpness = 0.2f,
                warmthDelta = 0f
            )
        }

        if (m.dynamicRange > 0.82f) {
            return SceneRecommendation(
                sceneType = SceneType.HIGH_CONTRAST,
                confidence = 0.80f,
                tipAr = "تباين درامي ممتاز • «لايكا أصلي» أو «نوار كلاسيك» يبرز العمق",
                exposureDelta = 0f,
                shadowLift = 0f,
                denoise = 0f,
                sharpness = 0.2f,
                warmthDelta = wbNudge
            )
        }

        return SceneRecommendation(
            sceneType = SceneType.BALANCED,
            confidence = 0.78f,
            tipAr = "إضاءة متوازنة • جاهز لالتقاط صورة سينمائية عالية النقاء",
            exposureDelta = 0f,
            shadowLift = 0f,
            denoise = 0f,
            sharpness = 0.15f,
            warmthDelta = wbNudge
        )
    }
}
