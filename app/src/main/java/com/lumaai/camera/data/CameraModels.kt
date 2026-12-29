package com.lumaai.camera.data

import android.net.Uri
import android.util.Size

enum class CameraMode(val titleAr: String, val subtitleAr: String, val tag: String) {
    CINEMA("سينمائي", "ألوان أفلام وعمق حقيقي", "CINE"),
    PHOTO("صورة نقية", "أعلى دقة أصلية بدون تشويه", "HQ"),
    NIGHT("ليلي OIS", "إضاءة ليلية وتوهج Halation", "NIGHT"),
    PRO("احترافي PRO", "ISO • الغالق • DNG RAW", "PRO"),
    VIDEO("فيديو 4K", "تصوير سينمائي مستقر", "4K"),
    PORTRAIT("بورتريه", "ألوان بشرة كوداك وتوازن طبيعي", "PORT")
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
    RATIO_4_3("4:3 كامل الحساس", "4:3"),
    RATIO_16_9("16:9 عريض", "16:9"),
    RATIO_239_1("2.39:1 سينمائي", "2.39:1"),
    RATIO_1_1("1:1 مربع", "1:1")
}

enum class ImageOutputFormat(val titleAr: String, val extension: String, val mimeType: String) {
    JPEG_MAX("JPEG 100% (أقصى دقة)", "jpg", "image/jpeg"),
    JPEG_HIGH("JPEG 95% (ممتاز)", "jpg", "image/jpeg"),
    PNG_LOSSLESS("PNG (بدون فقدان)", "png", "image/png"),
    WEBP_HIGH("WebP (جودة عالية)", "webp", "image/webp")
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
    INCANDESCENT("تنجستن دافئ", 3200),
    FLUORESCENT("فلورسنت", 4200)
}

enum class SceneType(val titleAr: String, val badgeColorHex: Long) {
    BALANCED("مشهد متوازن", 0xFF38BDF8),
    LOW_LIGHT("إضاءة منخفضة", 0xFF818CF8),
    NIGHT("مشهد ليلي", 0xFF6366F1),
    BACKLIT_HDR("إضاءة خلفية (HDR)", 0xFFF5B73B),
    PORTRAIT("وجه / بورتريه", 0xFFF472B6),
    NATURE("طبيعة / سماء", 0xFF22C55E),
    FOOD("طعام / ألوان دافئة", 0xFFFB923C),
    DOCUMENT("نص / مستند", 0xFFE2E8F0),
    HIGH_CONTRAST("تباين درامي", 0xFFF5B73B)
}

enum class PanelTab(val titleAr: String) {
    FILTERS("أفلام سينمائية"),
    CINEMA_FX("الملمس والسينما"),
    TONE("الإضاءة والألوان"),
    MANUAL("يدوي PRO")
}

/**
 * 3-Way DaVinci-style Filmic Color Grading preset in linear light.
 * lift = shadow tint (-1..+1), gamma = midtone bias, gain = highlight tint.
 */
data class LutPreset(
    val id: String,
    val nameAr: String,
    val subtitleAr: String,
    val accentHex: Long,
    val isPurePassthrough: Boolean = false,
    // Tone curve shaping
    val exposure: Float = 0f,          // EV stops (-1..+1)
    val filmContrast: Float = 0f,      // Smooth ACES-style S-curve strength (0..1)
    val blackPoint: Float = 0f,        // Negative crushes blacks deeper; positive lifts faded matte black (-0.12..+0.12)
    val highlightRolloff: Float = 0f,  // Silky highlight compression (0..1)
    // Color grading
    val saturation: Float = 0f,        // -1..+1
    val vibrance: Float = 0f,          // -1..+1
    val warmth: Float = 0f,            // -1..+1
    val tint: Float = 0f,              // -1..+1
    // 3-way RGB offsets for Lift (shadows) / Gain (highlights) in linear light
    val shadowR: Float = 0f,
    val shadowG: Float = 0f,
    val shadowB: Float = 0f,
    val midR: Float = 0f,
    val midG: Float = 0f,
    val midB: Float = 0f,
    val highR: Float = 0f,
    val highG: Float = 0f,
    val highB: Float = 0f,
    // Optical film finish
    val halation: Float = 0f,          // Warm red/amber glow around strong light sources (0..1)
    val filmGrain: Float = 0f,         // Organic luminance 35mm grain (0..1)
    val vignette: Float = 0f,          // Soft optical full-frame falloff (0..1)
    val monochrome: Boolean = false
)

object LutPresets {
    val ALL: List<LutPreset> = listOf(
        LutPreset(
            id = "leica_auth",
            nameAr = "لايكا أصلي",
            subtitleAr = "عمق وظلال فاخرة",
            accentHex = 0xFFE11D48,
            exposure = -0.10f,
            filmContrast = 0.58f,
            blackPoint = -0.025f,
            highlightRolloff = 0.55f,
            saturation = -0.08f,
            vibrance = 0.14f,
            warmth = 0.05f,
            shadowR = -0.01f, shadowG = 0.00f, shadowB = 0.02f,
            highR = 0.03f, highG = 0.01f, highB = -0.02f,
            filmGrain = 0.12f,
            vignette = 0.28f
        ),
        LutPreset(
            id = "leica_viv",
            nameAr = "لايكا حيوي",
            subtitleAr = "تباين وألوان نقية",
            accentHex = 0xFFF59E0B,
            exposure = -0.04f,
            filmContrast = 0.45f,
            blackPoint = -0.015f,
            highlightRolloff = 0.50f,
            saturation = 0.10f,
            vibrance = 0.24f,
            warmth = 0.08f,
            shadowR = -0.01f, shadowG = 0.00f, shadowB = 0.015f,
            highR = 0.03f, highG = 0.02f, highB = -0.015f,
            filmGrain = 0.06f,
            vignette = 0.18f
        ),
        LutPreset(
            id = "cinestill_800t",
            nameAr = "سينما 800T",
            subtitleAr = "توهج نيون ليلي",
            accentHex = 0xFF06B6D4,
            exposure = -0.08f,
            filmContrast = 0.52f,
            blackPoint = 0.01f,
            highlightRolloff = 0.65f,
            saturation = 0.06f,
            vibrance = 0.16f,
            warmth = -0.18f,
            shadowR = -0.045f, shadowG = 0.015f, shadowB = 0.06f,
            midR = -0.01f, midG = 0.005f, midB = 0.02f,
            highR = 0.06f, highG = 0.01f, highB = -0.04f,
            halation = 0.65f,
            filmGrain = 0.26f,
            vignette = 0.30f
        ),
        LutPreset(
            id = "kodak_portra",
            nameAr = "كوداك 400",
            subtitleAr = "بشرة ناعمة دافئة",
            accentHex = 0xFFFB923C,
            exposure = 0.06f,
            filmContrast = 0.30f,
            blackPoint = 0.028f,
            highlightRolloff = 0.72f,
            saturation = -0.04f,
            vibrance = 0.18f,
            warmth = 0.18f,
            tint = 0.04f,
            shadowR = 0.015f, shadowG = 0.01f, shadowB = 0.02f,
            midR = 0.03f, midG = 0.01f, midB = -0.015f,
            highR = 0.04f, highG = 0.02f, highB = -0.03f,
            halation = 0.18f,
            filmGrain = 0.18f,
            vignette = 0.16f
        ),
        LutPreset(
            id = "teal_cinema",
            nameAr = "هوليوود",
            subtitleAr = "Teal & Orange",
            accentHex = 0xFF0EA5E9,
            exposure = -0.08f,
            filmContrast = 0.62f,
            blackPoint = -0.02f,
            highlightRolloff = 0.60f,
            saturation = 0.04f,
            vibrance = 0.20f,
            warmth = 0.04f,
            shadowR = -0.055f, shadowG = 0.01f, shadowB = 0.055f,
            midR = 0.02f, midG = 0.005f, midB = -0.01f,
            highR = 0.07f, highG = 0.025f, highB = -0.05f,
            halation = 0.22f,
            filmGrain = 0.16f,
            vignette = 0.32f
        ),
        LutPreset(
            id = "fuji_eterna",
            nameAr = "فوجي إيترنا",
            subtitleAr = "أفلام هادئة ناعمة",
            accentHex = 0xFF10B981,
            exposure = 0.02f,
            filmContrast = 0.22f,
            blackPoint = 0.038f,
            highlightRolloff = 0.78f,
            saturation = -0.22f,
            vibrance = 0.10f,
            warmth = -0.04f,
            tint = -0.04f,
            shadowR = -0.02f, shadowG = 0.015f, shadowB = 0.02f,
            highR = 0.015f, highG = 0.015f, highB = -0.01f,
            filmGrain = 0.20f,
            vignette = 0.20f
        ),
        LutPreset(
            id = "golden_anamorphic",
            nameAr = "ذهبي غروب",
            subtitleAr = "دفء وسحر فيلمي",
            accentHex = 0xFFFBBF24,
            exposure = 0.00f,
            filmContrast = 0.44f,
            blackPoint = 0.016f,
            highlightRolloff = 0.68f,
            saturation = 0.06f,
            vibrance = 0.24f,
            warmth = 0.28f,
            tint = 0.05f,
            shadowR = 0.02f, shadowG = 0.00f, shadowB = -0.01f,
            highR = 0.075f, highG = 0.035f, highB = -0.055f,
            halation = 0.45f,
            filmGrain = 0.18f,
            vignette = 0.26f
        ),
        LutPreset(
            id = "moody_emerald",
            nameAr = "زمردي غامق",
            subtitleAr = "طابع إيديتوريال فخم",
            accentHex = 0xFF059669,
            exposure = -0.14f,
            filmContrast = 0.56f,
            blackPoint = -0.01f,
            highlightRolloff = 0.62f,
            saturation = -0.20f,
            vibrance = 0.12f,
            warmth = -0.06f,
            shadowR = -0.035f, shadowG = 0.02f, shadowB = 0.015f,
            highR = 0.03f, highG = 0.025f, highB = -0.015f,
            filmGrain = 0.18f,
            vignette = 0.36f
        ),
        LutPreset(
            id = "noir_film",
            nameAr = "نوار كلاسيك",
            subtitleAr = "أبيض وأسود سينمائي",
            accentHex = 0xFFE2E8F0,
            exposure = -0.10f,
            filmContrast = 0.72f,
            blackPoint = -0.03f,
            highlightRolloff = 0.55f,
            filmGrain = 0.30f,
            vignette = 0.38f,
            monochrome = true
        ),
        LutPreset(
            id = "clean_native",
            nameAr = "نقي أصلي",
            subtitleAr = "بدون تعديل ألوان",
            accentHex = 0xFF94A3B8,
            isPurePassthrough = true
        )
    )

    fun byId(id: String): LutPreset = ALL.firstOrNull { it.id == id } ?: ALL.first()
}

data class EnhancementSettings(
    // v2 Philosophy: NEVER destroy optical detail with fake CPU blur/sharpen by default!
    val aiCoachEnabled: Boolean = true,      // Live scene analysis & metering advice only (non-destructive)
    val presetId: String = "leica_auth",     // Leica Authentic cinema default!
    val presetIntensity: Float = 0.85f,      // 0..1
    val filmContrast: Float = 0.0f,          // Extra ACES S-curve (-0.5..+0.8)
    val highlightProtection: Float = 0.35f,  // Silky highlight roll-off (0..1)
    val blackPoint: Float = 0.0f,            // Negative = deeper black, Positive = matte fade (-0.1..+0.1)
    val halation: Float = 0.0f,              // Extra optical red-amber glow (0..1)
    val filmGrain: Float = 0.0f,             // Extra fine 35mm organic grain (0..1)
    val luminanceClarity: Float = 0.0f,      // Gentle luminance-only micro-contrast (0..1, default OFF!)
    val exposure: Float = 0f,                // -1..+1 EV grade offset
    val saturation: Float = 0f,              // -1..+1
    val vibrance: Float = 0f,                // -1..+1
    val warmth: Float = 0f,                  // -1..+1
    val tint: Float = 0f,                    // -1..+1
    val vignette: Float = 0f,                // 0..1
    val cinemaMeterBiasEv: Float = -0.3f     // Hardware AE metering bias (-0.7..+0.3) to protect skies/highlights!
)

data class ProManualSettings(
    val isoAuto: Boolean = true,
    val isoValue: Int = 100,
    val shutterAuto: Boolean = true,
    val shutterNanos: Long = 8_000_000L,    // 1/125s default
    val focusAuto: Boolean = true,
    val focusDistance: Float = 0f,          // diopters (0 = infinity)
    val whiteBalancePreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    val hardwareEdgeHighQuality: Boolean = true,
    val hardwareNrHighQuality: Boolean = true,
    val opticalStabilizationOn: Boolean = true,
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
    val tipAr: String = "جاري قراءة الإضاءة والمشهد...",
    val detectedLabels: List<String> = emptyList(),
    val faceCount: Int = 0,
    val faces: List<DetectedFaceBox> = emptyList(),
    val avgLuminance: Float = 0.5f,
    val dynamicRange: Float = 0.5f,
    val shadowClipRatio: Float = 0f,
    val highlightClipRatio: Float = 0f,
    val colorCastWarmth: Float = 0f,
    val sharpnessScore: Float = 0.5f,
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

data class CameraLensOption(
    val cameraId: String,
    val label: String,           // e.g. "0.6x", "1x", "2x", "Macro"
    val focalLengthMm: Float,
    val isFront: Boolean = false
)

data class DeviceCameraCapabilities(
    val cameraId: String = "0",
    val hardwareLevel: String = "غير معروف",
    val maxPhotoSize: Size? = null,
    val maxMegapixels: Float = 0f,
    val supportedPhotoSizes: List<Size> = emptyList(),
    val availableLenses: List<CameraLensOption> = emptyList(),
    val isoRange: IntRange = 50..3200,
    val exposureTimeRangeNanos: LongRange = 100_000L..1_000_000_000L,
    val minFocusDistance: Float = 0f,
    val supportsRaw: Boolean = false,
    val supportsOis: Boolean = false,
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
    val captureRawDng: Boolean = false,   // Real Camera2 16-bit sensor RAW/DNG save!
    val gridType: GridType = GridType.RULE_OF_THIRDS,
    val showHistogram: Boolean = true,
    val showLeveler: Boolean = true,
    val showFaceBoxes: Boolean = false,   // Clean unobstructed cinema viewfinder by default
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
    val isRawDng: Boolean = false,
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
