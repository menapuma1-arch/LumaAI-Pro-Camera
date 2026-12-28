package com.lumaai.camera.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.lumaDataStore by preferencesDataStore(name = "luma_camera_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val OUTPUT_FORMAT = stringPreferencesKey("output_format")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val VIDEO_STAB = booleanPreferencesKey("video_stab")
        val RES_INDEX = intPreferencesKey("res_index")
        val GRID_TYPE = stringPreferencesKey("grid_type")
        val SHOW_HISTOGRAM = booleanPreferencesKey("show_histogram")
        val SHOW_LEVELER = booleanPreferencesKey("show_leveler")
        val SHOW_FACE_BOXES = booleanPreferencesKey("show_face_boxes")
        val SHOW_AI_TIP = booleanPreferencesKey("show_ai_tip")
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        val HAPTICS = booleanPreferencesKey("haptics")
        val VOLUME_SHUTTER = booleanPreferencesKey("volume_shutter")
        val MIRROR_FRONT = booleanPreferencesKey("mirror_front")
        val SAVE_ORIGINAL = booleanPreferencesKey("save_original")
        val FRONT_SCREEN_FLASH = booleanPreferencesKey("front_screen_flash")
        val PREFER_EXTENSIONS = booleanPreferencesKey("prefer_extensions")

        val AI_AUTO = booleanPreferencesKey("ai_auto")
        val AI_STRENGTH = floatPreferencesKey("ai_strength")
        val AUTO_HDR = floatPreferencesKey("auto_hdr")
        val SHARPNESS = floatPreferencesKey("sharpness")
        val DENOISE = floatPreferencesKey("denoise")
        val BOKEH = floatPreferencesKey("bokeh")
        val BEAUTY = floatPreferencesKey("beauty")
        val MULTI_FRAME = intPreferencesKey("multi_frame")
        val PRESET_ID = stringPreferencesKey("preset_id")
    }

    val userPreferences: Flow<UserPreferences> = context.lumaDataStore.data.map { prefs ->
        UserPreferences(
            outputFormat = prefs[Keys.OUTPUT_FORMAT]?.let { runCatching { ImageOutputFormat.valueOf(it) }.getOrNull() }
                ?: ImageOutputFormat.JPEG_MAX,
            videoQuality = prefs[Keys.VIDEO_QUALITY]?.let { runCatching { VideoQualityMode.valueOf(it) }.getOrNull() }
                ?: VideoQualityMode.UHD_4K,
            videoStabilization = prefs[Keys.VIDEO_STAB] ?: true,
            selectedResolutionIndex = prefs[Keys.RES_INDEX] ?: 0,
            gridType = prefs[Keys.GRID_TYPE]?.let { runCatching { GridType.valueOf(it) }.getOrNull() }
                ?: GridType.RULE_OF_THIRDS,
            showHistogram = prefs[Keys.SHOW_HISTOGRAM] ?: true,
            showLeveler = prefs[Keys.SHOW_LEVELER] ?: true,
            showFaceBoxes = prefs[Keys.SHOW_FACE_BOXES] ?: true,
            showAiTipBanner = prefs[Keys.SHOW_AI_TIP] ?: true,
            shutterSoundEnabled = prefs[Keys.SHUTTER_SOUND] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            volumeKeyShutter = prefs[Keys.VOLUME_SHUTTER] ?: true,
            mirrorFrontCamera = prefs[Keys.MIRROR_FRONT] ?: true,
            saveOriginalCopy = prefs[Keys.SAVE_ORIGINAL] ?: false,
            frontScreenFlash = prefs[Keys.FRONT_SCREEN_FLASH] ?: true,
            preferHardwareExtensions = prefs[Keys.PREFER_EXTENSIONS] ?: true
        )
    }

    val savedEnhancements: Flow<EnhancementSettings> = context.lumaDataStore.data.map { prefs ->
        EnhancementSettings(
            aiAutoEnabled = prefs[Keys.AI_AUTO] ?: true,
            aiStrength = prefs[Keys.AI_STRENGTH] ?: 0.72f,
            autoHdr = prefs[Keys.AUTO_HDR] ?: 0.55f,
            superSharpness = prefs[Keys.SHARPNESS] ?: 0.45f,
            noiseReduction = prefs[Keys.DENOISE] ?: 0.35f,
            portraitBokeh = prefs[Keys.BOKEH] ?: 0.55f,
            beautySmooth = prefs[Keys.BEAUTY] ?: 0.25f,
            multiFrameCount = prefs[Keys.MULTI_FRAME] ?: 1,
            presetId = prefs[Keys.PRESET_ID] ?: "natural"
        )
    }

    suspend fun savePreferences(p: UserPreferences) {
        context.lumaDataStore.edit { prefs ->
            prefs[Keys.OUTPUT_FORMAT] = p.outputFormat.name
            prefs[Keys.VIDEO_QUALITY] = p.videoQuality.name
            prefs[Keys.VIDEO_STAB] = p.videoStabilization
            prefs[Keys.RES_INDEX] = p.selectedResolutionIndex
            prefs[Keys.GRID_TYPE] = p.gridType.name
            prefs[Keys.SHOW_HISTOGRAM] = p.showHistogram
            prefs[Keys.SHOW_LEVELER] = p.showLeveler
            prefs[Keys.SHOW_FACE_BOXES] = p.showFaceBoxes
            prefs[Keys.SHOW_AI_TIP] = p.showAiTipBanner
            prefs[Keys.SHUTTER_SOUND] = p.shutterSoundEnabled
            prefs[Keys.HAPTICS] = p.hapticsEnabled
            prefs[Keys.VOLUME_SHUTTER] = p.volumeKeyShutter
            prefs[Keys.MIRROR_FRONT] = p.mirrorFrontCamera
            prefs[Keys.SAVE_ORIGINAL] = p.saveOriginalCopy
            prefs[Keys.FRONT_SCREEN_FLASH] = p.frontScreenFlash
            prefs[Keys.PREFER_EXTENSIONS] = p.preferHardwareExtensions
        }
    }

    suspend fun saveEnhancements(e: EnhancementSettings) {
        context.lumaDataStore.edit { prefs ->
            prefs[Keys.AI_AUTO] = e.aiAutoEnabled
            prefs[Keys.AI_STRENGTH] = e.aiStrength
            prefs[Keys.AUTO_HDR] = e.autoHdr
            prefs[Keys.SHARPNESS] = e.superSharpness
            prefs[Keys.DENOISE] = e.noiseReduction
            prefs[Keys.BOKEH] = e.portraitBokeh
            prefs[Keys.BEAUTY] = e.beautySmooth
            prefs[Keys.MULTI_FRAME] = e.multiFrameCount
            prefs[Keys.PRESET_ID] = e.presetId
        }
    }
}
