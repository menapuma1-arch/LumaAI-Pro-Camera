package com.lumaai.camera.data

import android.net.Uri
import android.util.Size

enum class CameraMode(val titleAr: String, val subtitleAr: String, val tag: String) {
    AI_AUTO("AI تلقائي", "تحسين ذكي مباشر", "AI"),
    PORTRAIT("بورتريه", "عزل الخلفية بالذكاء", "BOKEH"),
    NIGHT("ليلي", "تكديس إطارات ومنع التشويش", "NIGHT"),
    PRO("احترافي", "تحكم يدوي كامل", "PRO"),
    VIDEO("فيديو 4K", "تصوير مستقر عالي الدقة", "VIDEO"),
    DOCUMENT("مسح نصي", "توضيح الأوراق والنصوص", "SCAN")
}

enum class GridType(val titleAr: String) {
    NONE("إيقاف"),
    RULE_OF_THIRDS("3×3"),
    GRID_4X4("4×4"),
    GOLDEN_RATIO("ذهبية"),
    CROSSHAIR("تقاطع")
}

enum class FlashMode(val titleAr: String) {
    OFF("إيقاف"),
    AUTO("تلقائي"),
    ON("تشغيل"),
    TORCH("كشاف")
}

enum class AspectRatioMode(val titleAr: String, val ratioLabel: String) {
    RATIO_4_3("4:3 كامل", "4:3"),
    RATIO_16_9("16:9 عريض", "16:9"),
    RATIO_1_1("1:1 مربع", "1:1")
}

enum class ImageOutputFormat(val titleAr: String, val extension: String, val mimeType: String) {
    JPEG_MAX("JPEG 100% (أقصى دقة)", "jpg", "image/jpeg"),
    JPEG_HIGH("JPEG 92% (متوازن)", "jpg", "image/jpeg"),
    PNG_LOSSLESS("PNG (بدون فقدان)", "png", "image/png"),
    WEBP_HIGH("WebP (ذكي عالي)", "webp", "image/webp")
}

enum class VideoQualityMode(val titleAr: String, val shortLabel: String) {
    UHD_4K("4K UHD (2160p)", "4K"),
    FHD_1080P("Full HD (1080p)", "1080p"),
    HD_720P("HD (720p)", "720p")
}

enum class WhiteBalancePreset(val titleAr: String, val kelvin: Int) {
    AUTO("تلقائي", 5500),
    DAYLIGHT("ضوء النهار", 5600),
    CLOUDY("غائم", 6500),
    SHADE("ظل", 7500),
    INCANDESCENT("إضاءة دافئة", 3200),
    FLUORESCENT("فلورسنت", 4200)
}

enum class SceneType(val titleAr: String, val badgeColorHex: Long) {
    BALANCED("مشهد متوازن", 0xFF38BDF8),
    LOW_LIGHT("إضاءة منخفضة", 0xFF818CF8),
    NIGHT("مشهد ليلي", 0xFF6366F1),
    BACKLIT_HDR("إضاءة خلفية (HDR)", 0xFFF5B73B),
    PORTRAIT("وجه / بورتريه", 0xFFF472B6),
    NATURE("طبيعة / سماء", 0xFF22C55E),
    FOOD("طعام / ألوان غنية", 0xFFFB923C),
    DOCUMENT("نص / مستند", 0xFFE2E8F0),
    HIGH_CONTRAST("تباين عالي", 0xFF38BDF8)
}

enum class PanelTab(val titleAr: String) {
    FILTERS("فلاتر"),
    AI_ENGINE("الذكاء AI"),
    TONE("ألوان وإضاءة"),
    MANUAL("يدوي PRO")
}

data class LutPreset(
    val id: String,
    val nameAr: String,
    val accentHex: Long,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val sharpness: Float = 0f,
    val vignette: Float = 0f,
    val monochrome: Boolean = false,
    val tealOrangeSplit: Float = 0f
)

object LutPresets {
    val ALL: List<LutPreset> = listOf(
        LutPreset("natural", "طبيعي", 0xFF94A3B8),
        LutPreset(
            id = "ai_vivid",
            nameAr = "AI نابض",
            accentHex = 0xFF22C55E,
            contrast = 0.14f,
            saturation = 0.22f,
            vibrance = 0.28f,
            shadows = 0.18f,
            highlights = -0.10f,
            sharpness = 0.22f
        ),
        LutPreset(
            id = "leica_mono",
            nameAr = "أبيض وأسود",
            accentHex = 0xFFE2E8F0,
            contrast = 0.34f,
            shadows = -0.06f,
            highlights = 0.12f,
            sharpness = 0.25f,
            vignette = 0.28f,
            monochrome = true
        ),
        LutPreset(
            id = "warm_film",
            nameAr = "فيلم دافئ",
            accentHex = 0xFFF59E0B,
            exposure = 0.04f,
            contrast = 0.10f,
            saturation = 0.08f,
            warmth = 0.30f,
            shadows = 0.12f,
            vignette = 0.22f
        ),
        LutPreset(
            id = "teal_orange",
            nameAr = "سينمائي",
            accentHex = 0xFF06B6D4,
            contrast = 0.20f,
            saturation = 0.16f,
            vibrance = 0.22f,
            warmth = 0.10f,
            tealOrangeSplit = 0.65f,
            vignette = 0.18f
        ),
        LutPreset(
            id = "golden_hour",
            nameAr = "الساعة الذهبية",
            accentHex = 0xFFFBBF24,
            exposure = 0.06f,
            contrast = 0.08f,
            vibrance = 0.26f,
            warmth = 0.42f,
            tint = 0.10f,
            shadows = 0.16f
        ),
        LutPreset(
            id = "night_clear",
            nameAr = "ليل نقي",
            accentHex = 0xFF818CF8,
            exposure = 0.12f,
            contrast = 0.18f,
            shadows = 0.38f,
            highlights = -0.20f,
            warmth = -0.14f,
            sharpness = 0.20f
        ),
        LutPreset(
            id = "portrait_soft",
            nameAr = "بورتريه ناعم",
            accentHex = 0xFFF472B6,
            exposure = 0.06f,
            contrast = -0.04f,
            saturation = -0.04f,
            vibrance = 0.15f,
            warmth = 0.10f,
            tint = 0.06f,
            shadows = 0.22f
        ),
        LutPreset(
            id = "fuji_chrome",
            nameAr = "كلاسيك كروم",
            accentHex = 0xFF10B981,
            contrast = 0.22f,
            saturation = -0.12f,
            vibrance = 0.14f,
            warmth = -0.08f,
            tint = -0.06f,
            highlights = -0.16f,
            shadows = 0.10f
        ),
        LutPreset(
            id = "moody_matte",
            nameAr = "غامق فخم",
            accentHex = 0xFF64748B,
            exposure = -0.08f,
            contrast = 0.12f,
            saturation = -0.18f,
            warmth = -0.10f,
            shadows = 0.15f,
            vignette = 0.36f
        )
    )

    fun byId(id: String): LutPreset = ALL.firstOrNull { it.id == id } ?: ALL.first()
}

data class EnhancementSettings(
    val aiAutoEnabled: Boolean = true,
    val aiStrength: Float = 0.72f,          // 0f..1f
    val autoHdr: Float = 0.55f,             // 0f..1f (shadow recovery + highlight compression)
    val superSharpness: Float = 0.45f,      // 0f..1f
    val noiseReduction: Float = 0.35f,      // 0f..1f
    val portraitBokeh: Float = 0.55f,       // 0f..1f
    val beautySmooth: Float = 0.25f,        // 0f..1f
    val multiFrameCount: Int = 1,           // 1, 3, 5
    val documentBw: Boolean = false,
    // Tone tuning (-1f..1f or 0f..1f)
    val presetId: String = "natural",
    val presetIntensity: Float = 0.85f,     // 0f..1f
    val exposure: Float = 0f,               // -1f..1f
    val contrast: Float = 0f,               // -1f..1f
    val saturation: Float = 0f,             // -1f..1f
    val vibrance: Float = 0f,               // -1f..1f
    val warmth: Float = 0f,                 // -1f..1f
    val tint: Float = 0f,                   // -1f..1f
    val highlights: Float = 0f,             // -1f..1f
    val shadows: Float = 0f,                // -1f..1f
    val vignette: Float = 0f                // 0f..1f
)

data class ProManualSettings(
    val isoAuto: Boolean = true,
    val isoValue: Int = 400,
    val shutterAuto: Boolean = true,
    val shutterNanos: Long = 8_000_000L,    // 1/125s default
    val focusAuto: Boolean = true,
    val focusDistance: Float = 0f,          // diopters (0 = infinity)
    val whiteBalancePreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    val hardwareEdgeHighQuality: Boolean = true,
    val hardwareNrHighQuality: Boolean = true,
    val aeLocked: Boolean = false
)

data class DetectedFaceBox(
    val normalizedLeft: Float,
    val normalizedTop: Float,
    val normalizedRight: Float,
    val normalizedBottom: Float,
    val smilingProbability: Float? = null,
    val leftEyeOpenProb: Float? = null,
    val rightEyeOpenProb: Float? = null
)

data class AiAnalysisState(
    val sceneType: SceneType = SceneType.BALANCED,
    val confidence: Float = 0.0f,
    val tipAr: String = "جاهز للتحليل الذكي المباشر...",
    val detectedLabels: List<String> = emptyList(),
    val faceCount: Int = 0,
    val faces: List<DetectedFaceBox> = emptyList(),
    val avgLuminance: Float = 0.5f,          // 0..1
    val dynamicRange: Float = 0.5f,          // 0..1
    val shadowClipRatio: Float = 0f,         // 0..1
    val highlightClipRatio: Float = 0f,      // 0..1
    val colorCastWarmth: Float = 0f,         // -1..1 (+ warm, - cool)
    val sharpnessScore: Float = 0.5f,        // 0..1
    val recommendedExposureDelta: Float = 0f,
    val recommendedShadowLift: Float = 0f,
    val recommendedDenoise: Float = 0f,
    val recommendedSharpness: Float = 0f,
    val recommendedWarmthDelta: Float = 0f,
    val histogram: FloatArray = FloatArray(32) { 0f }
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AiAnalysisState) return false
        return sceneType == other.sceneType &&
            confidence == other.confidence &&
            tipAr == other.tipAr &&
            faceCount == other.faceCount &&
            faces == other.faces &&
            avgLuminance == other.avgLuminance &&
            dynamicRange == other.dynamicRange &&
            histogram.contentEquals(other.histogram)
    }

    override fun hashCode(): Int {
        var result = sceneType.hashCode()
        result = 31 * result + faceCount
        result = 31 * result + avgLuminance.hashCode()
        result = 31 * result + histogram.contentHashCode()
        return result
    }
}

data class DeviceCameraCapabilities(
    val cameraId: String = "0",
    val hardwareLevel: String = "غير معروف",
    val maxPhotoSize: Size? = null,
    val maxMegapixels: Float = 0f,
    val supportedPhotoSizes: List<Size> = emptyList(),
    val isoRange: IntRange = 100..3200,
    val exposureTimeRangeNanos: LongRange = 100_000L..1_000_000_000L,
    val minFocusDistance: Float = 0f,
    val supportsRaw: Boolean = false,
    val supportsHdrExtension: Boolean = false,
    val supportsNightExtension: Boolean = false,
    val supportsBokehExtension: Boolean = false,
    val supportsFaceRetouchExtension: Boolean = false,
    val supportsAutoExtension: Boolean = false,
    val minZoom: Float = 1f,
    val maxZoom: Float = 8f,
    val sensorFocalLengths: List<Float> = emptyList()
)

data class UserPreferences(
    val outputFormat: ImageOutputFormat = ImageOutputFormat.JPEG_MAX,
    val videoQuality: VideoQualityMode = VideoQualityMode.UHD_4K,
    val videoStabilization: Boolean = true,
    val selectedResolutionIndex: Int = 0, // 0 = MAX resolution
    val gridType: GridType = GridType.RULE_OF_THIRDS,
    val showHistogram: Boolean = true,
    val showLeveler: Boolean = true,
    val showFaceBoxes: Boolean = true,
    val showAiTipBanner: Boolean = true,
    val shutterSoundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val volumeKeyShutter: Boolean = true,
    val mirrorFrontCamera: Boolean = true,
    val saveOriginalCopy: Boolean = false,
    val frontScreenFlash: Boolean = true,
    val preferHardwareExtensions: Boolean = true
)

data class CapturedMediaItem(
    val uri: Uri,
    val isVideo: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val fileSizeBytes: Long = 0L,
    val appliedSummaryAr: String = "",
    val timestampMs: Long = System.currentTimeMillis()
) {
    val megapixels: Float
        get() = if (width > 0 && height > 0) (width.toLong() * height.toLong()) / 1_000_000f else 0f
}

fun formatShutterSpeed(nanos: Long): String {
    val seconds = nanos / 1_000_000_000.0
    return if (seconds >= 0.3) {
        String.format("%.1f\"", seconds)
    } else {
        val denom = (1.0 / seconds).toInt().coerceAtLeast(1)
        "1/$denom"
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format("%.2f MB", mb) else String.format("%d KB", bytes / 1024L)
}
