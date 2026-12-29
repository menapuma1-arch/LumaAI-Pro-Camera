package com.lumaai.camera.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaActionSound
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.lumaai.camera.camera.CameraControllerManager
import com.lumaai.camera.camera.RawCaptureManager
import com.lumaai.camera.data.AiAnalysisState
import com.lumaai.camera.data.AspectRatioMode
import com.lumaai.camera.data.CameraMode
import com.lumaai.camera.data.CapturedMediaItem
import com.lumaai.camera.data.DeviceCameraCapabilities
import com.lumaai.camera.data.EnhancementSettings
import com.lumaai.camera.data.FlashMode
import com.lumaai.camera.data.GridType
import com.lumaai.camera.data.LutPresets
import com.lumaai.camera.data.PanelTab
import com.lumaai.camera.data.ProManualSettings
import com.lumaai.camera.data.SettingsRepository
import com.lumaai.camera.data.UserPreferences
import com.lumaai.camera.processing.EffectiveRecipe
import com.lumaai.camera.processing.ImageEnhancer
import com.lumaai.camera.util.HorizonSensorManager
import com.lumaai.camera.util.MediaStorageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CameraUiState(
    val mode: CameraMode = CameraMode.CINEMA,
    val useFrontCamera: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
    val aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_4_3,
    val timerSeconds: Int = 0,
    val countdownRemaining: Int = 0,
    val isCapturing: Boolean = false,
    val captureStatusAr: String? = null,
    val isShutterFlashing: Boolean = false,
    val isFrontFlashScreenActive: Boolean = false,
    val isRecordingVideo: Boolean = false,
    val isVideoPaused: Boolean = false,
    val recordingElapsedSeconds: Int = 0,
    val zoomRatio: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 8f,
    val exposureEvStops: Float = -0.3f,
    val rollAngleDeg: Float = 0f,
    val isControlsDrawerOpen: Boolean = false,
    val activePanelTab: PanelTab = PanelTab.FILTERS,
    val isSettingsOpen: Boolean = false,
    val isGalleryOpen: Boolean = false,
    val compareOriginalLive: Boolean = false,
    val enhancements: EnhancementSettings = EnhancementSettings(),
    val proSettings: ProManualSettings = ProManualSettings(),
    val preferences: UserPreferences = UserPreferences(),
    val aiState: AiAnalysisState = AiAnalysisState(),
    val capabilities: DeviceCameraCapabilities = DeviceCameraCapabilities(),
    val recentMedia: List<CapturedMediaItem> = emptyList(),
    val selectedGalleryItem: CapturedMediaItem? = null,
    val toastMessage: String? = null
) {
    val activeRecipe: EffectiveRecipe
        get() = ImageEnhancer.resolveRecipe(mode, enhancements)
}

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = SettingsRepository(application)
    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var shutterSound: MediaActionSound? = null
    private var recordingTimerJob: Job? = null
    private var captureJob: Job? = null
    private var toastJob: Job? = null

    val cameraManager = CameraControllerManager(
        context = application,
        onAiAnalysis = { ai -> _uiState.update { it.copy(aiState = ai) } },
        onCapabilitiesUpdated = { caps -> _uiState.update { it.copy(capabilities = caps) } },
        onZoomStateChanged = { cur, min, max -> _uiState.update { it.copy(zoomRatio = cur, minZoom = min, maxZoom = max) } },
        onErrorMessage = { msg -> showToast(msg) }
    )

    private val horizonSensor = HorizonSensorManager(application) { angle ->
        _uiState.update { it.copy(rollAngleDeg = angle) }
    }

    init {
        runCatching {
            shutterSound = MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) }
        }
        viewModelScope.launch {
            val prefs = repo.userPreferences.first()
            val enh = repo.savedEnhancements.first()
            _uiState.update {
                it.copy(
                    preferences = prefs,
                    enhancements = enh,
                    exposureEvStops = enh.cinemaMeterBiasEv
                )
            }
        }
        refreshGallery()
    }

    fun startSensors() = horizonSensor.start()
    fun stopSensors() = horizonSensor.stop()

    fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        val state = _uiState.value
        viewModelScope.launch {
            cameraManager.bindCamera(
                lifecycleOwner = lifecycleOwner,
                previewView = previewView,
                useFrontCamera = state.useFrontCamera,
                mode = state.mode,
                aspectRatioMode = state.aspectRatio,
                flashMode = state.flashMode,
                proSettings = state.proSettings,
                prefs = state.preferences,
                cinemaMeterBiasEv = state.enhancements.cinemaMeterBiasEv
            )
        }
    }

    fun setMode(mode: CameraMode, lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        if (_uiState.value.isRecordingVideo) return
        _uiState.update {
            val nextPreset = when {
                mode == CameraMode.NIGHT && it.enhancements.presetId == "clean_native" -> "cinestill_800t"
                mode == CameraMode.PORTRAIT && it.enhancements.presetId == "leica_auth" -> "kodak_portra"
                else -> it.enhancements.presetId
            }
            it.copy(
                mode = mode,
                enhancements = it.enhancements.copy(presetId = nextPreset),
                exposureEvStops = if (mode == CameraMode.PHOTO) 0f else it.enhancements.cinemaMeterBiasEv,
                activePanelTab = when (mode) {
                    CameraMode.PRO -> PanelTab.MANUAL
                    CameraMode.CINEMA -> PanelTab.FILTERS
                    else -> it.activePanelTab
                }
            )
        }
        bindCamera(lifecycleOwner, previewView)
    }

    fun toggleFrontBackCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        if (_uiState.value.isRecordingVideo) return
        _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera, zoomRatio = 1f) }
        bindCamera(lifecycleOwner, previewView)
    }

    fun cycleFlashMode() {
        val next = when (_uiState.value.flashMode) {
            FlashMode.OFF -> FlashMode.AUTO
            FlashMode.AUTO -> FlashMode.ON
            FlashMode.ON -> FlashMode.TORCH
            FlashMode.TORCH -> FlashMode.OFF
        }
        _uiState.update { it.copy(flashMode = next) }
        cameraManager.setFlashMode(next)
        showToast("الفلاش: ${next.titleAr}")
    }

    fun cycleAspectRatio(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        val next = when (_uiState.value.aspectRatio) {
            AspectRatioMode.RATIO_4_3 -> AspectRatioMode.RATIO_16_9
            AspectRatioMode.RATIO_16_9 -> AspectRatioMode.RATIO_239_1
            AspectRatioMode.RATIO_239_1 -> AspectRatioMode.RATIO_1_1
            AspectRatioMode.RATIO_1_1 -> AspectRatioMode.RATIO_4_3
        }
        _uiState.update { it.copy(aspectRatio = next) }
        showToast("نسبة الأبعاد: ${next.titleAr}")
        if (next == AspectRatioMode.RATIO_16_9 && _uiState.value.mode == CameraMode.VIDEO) {
            bindCamera(lifecycleOwner, previewView)
        }
    }

    fun toggleRawDng() {
        val caps = _uiState.value.capabilities
        if (!caps.supportsRaw && !_uiState.value.preferences.captureRawDng) {
            showToast("العدسة الحالية لا تدعم التصوير الخام DNG")
            return
        }
        val next = !_uiState.value.preferences.captureRawDng
        updatePreferences { it.copy(captureRawDng = next) }
        showToast(if (next) "تم تفعيل RAW DNG (خام احترافي)" else "تم إيقاف RAW DNG")
    }

    fun cycleTimer() {
        val next = when (_uiState.value.timerSeconds) {
            0 -> 3
            3 -> 5
            5 -> 10
            else -> 0
        }
        _uiState.update { it.copy(timerSeconds = next) }
        showToast(if (next == 0) "المؤقت: إيقاف" else "المؤقت: $next ثوانٍ")
    }

    fun setZoom(ratio: Float) {
        val s = _uiState.value
        val clamped = ratio.coerceIn(s.minZoom, s.maxZoom)
        cameraManager.setZoomRatio(clamped)
    }

    fun setExposureEv(evStops: Float) {
        val clamped = evStops.coerceIn(-2f, 2f)
        _uiState.update { it.copy(exposureEvStops = clamped) }
        cameraManager.setExposureEv(clamped)
    }

    fun focusAtPoint(previewView: PreviewView, x: Float, y: Float) {
        cameraManager.focusAtPoint(previewView, x, y)
    }

    fun toggleControlsDrawer() {
        _uiState.update { it.copy(isControlsDrawerOpen = !it.isControlsDrawerOpen) }
    }

    fun selectPanelTab(tab: PanelTab) {
        _uiState.update { it.copy(activePanelTab = tab, isControlsDrawerOpen = true) }
    }

    fun setCompareOriginal(comparing: Boolean) {
        _uiState.update { it.copy(compareOriginalLive = comparing) }
    }

    fun setSettingsOpen(open: Boolean) {
        _uiState.update { it.copy(isSettingsOpen = open) }
    }

    fun setGalleryOpen(open: Boolean, item: CapturedMediaItem? = null) {
        _uiState.update {
            it.copy(
                isGalleryOpen = open,
                selectedGalleryItem = item ?: it.recentMedia.firstOrNull()
            )
        }
        if (open) refreshGallery()
    }

    fun selectGalleryItem(item: CapturedMediaItem) {
        _uiState.update { it.copy(selectedGalleryItem = item) }
    }

    fun updateEnhancements(transform: (EnhancementSettings) -> EnhancementSettings) {
        val updated = transform(_uiState.value.enhancements)
        _uiState.update { it.copy(enhancements = updated) }
        viewModelScope.launch { repo.saveEnhancements(updated) }
        cameraManager.setExposureEv(updated.cinemaMeterBiasEv)
    }

    fun resetToneAdjustments() {
        updateEnhancements {
            it.copy(
                presetId = "clean_native",
                presetIntensity = 0.85f,
                filmContrast = 0f,
                highlightProtection = 0.25f,
                blackPoint = 0f,
                halation = 0f,
                filmGrain = 0f,
                luminanceClarity = 0f,
                exposure = 0f,
                saturation = 0f,
                vibrance = 0f,
                warmth = 0f,
                tint = 0f,
                vignette = 0f,
                cinemaMeterBiasEv = -0.3f
            )
        }
        showToast("تم إعادة الضبط إلى الصورة النقية الأصلية")
    }

    fun updateProSettings(transform: (ProManualSettings) -> ProManualSettings) {
        val updated = transform(_uiState.value.proSettings)
        _uiState.update { it.copy(proSettings = updated) }
        cameraManager.applyLiveProSettings(updated)
    }

    fun updatePreferences(
        lifecycleOwner: LifecycleOwner? = null,
        previewView: PreviewView? = null,
        rebindNeeded: Boolean = false,
        transform: (UserPreferences) -> UserPreferences
    ) {
        val updated = transform(_uiState.value.preferences)
        _uiState.update { it.copy(preferences = updated) }
        viewModelScope.launch { repo.savePreferences(updated) }
        if (rebindNeeded && lifecycleOwner != null && previewView != null) {
            bindCamera(lifecycleOwner, previewView)
        }
    }

    fun cycleGridType() {
        val values = GridType.entries
        val cur = _uiState.value.preferences.gridType
        val next = values[(values.indexOf(cur) + 1) % values.size]
        updatePreferences { it.copy(gridType = next) }
        showToast("الشبكة: ${next.titleAr}")
    }

    fun triggerCapture(
        hasAudioPermission: Boolean,
        lifecycleOwner: LifecycleOwner? = null,
        previewView: PreviewView? = null
    ) {
        val state = _uiState.value
        if (state.mode == CameraMode.VIDEO) {
            if (state.isRecordingVideo) {
                cameraManager.stopVideoRecording()
                stopRecordingTimer()
                _uiState.update { it.copy(isRecordingVideo = false, isVideoPaused = false, recordingElapsedSeconds = 0) }
            } else {
                vibrateLight()
                cameraManager.startVideoRecording(
                    hasAudioPermission = hasAudioPermission,
                    onStarted = {
                        _uiState.update { it.copy(isRecordingVideo = true, isVideoPaused = false, recordingElapsedSeconds = 0) }
                        startRecordingTimer()
                    },
                    onFinished = { uri ->
                        stopRecordingTimer()
                        _uiState.update { it.copy(isRecordingVideo = false, isVideoPaused = false, recordingElapsedSeconds = 0) }
                        if (uri != null) showToast("تم حفظ الفيديو في المعرض")
                    }
                )
            }
            return
        }

        if (state.isCapturing || captureJob?.isActive == true) return
        captureJob = viewModelScope.launch {
            val timer = _uiState.value.timerSeconds
            if (timer > 0) {
                for (sec in timer downTo 1) {
                    _uiState.update { it.copy(countdownRemaining = sec) }
                    vibrateLight()
                    delay(1000L)
                }
                _uiState.update { it.copy(countdownRemaining = 0) }
            }
            executePhotoCapture(lifecycleOwner, previewView)
        }
    }

    fun togglePauseVideo() {
        val paused = _uiState.value.isVideoPaused
        cameraManager.togglePauseVideo(paused)
        _uiState.update { it.copy(isVideoPaused = !paused) }
    }

    private suspend fun executePhotoCapture(
        lifecycleOwner: LifecycleOwner?,
        previewView: PreviewView?
    ) {
        val state = _uiState.value
        val useFrontScreenFlash = state.useFrontCamera &&
            state.preferences.frontScreenFlash &&
            (state.flashMode == FlashMode.ON || (state.flashMode == FlashMode.AUTO && state.aiState.avgLuminance < 0.25f))

        _uiState.update {
            it.copy(
                isCapturing = true,
                isFrontFlashScreenActive = useFrontScreenFlash,
                captureStatusAr = if (state.preferences.captureRawDng) "جاري التقاط RAW DNG خام..." else "جاري الالتقاط..."
            )
        }

        if (useFrontScreenFlash) delay(150L)

        try {
            // Genuine Camera2 RAW_SENSOR -> .DNG mode
            if (state.preferences.captureRawDng && state.capabilities.supportsRaw && !state.useFrontCamera) {
                if (state.preferences.shutterSoundEnabled) {
                    runCatching { shutterSound?.play(MediaActionSound.SHUTTER_CLICK) }
                }
                vibrateLight()
                _uiState.update { it.copy(isShutterFlashing = true) }
                viewModelScope.launch {
                    delay(110L)
                    _uiState.update { it.copy(isShutterFlashing = false) }
                }

                cameraManager.unbindAllForRawCapture()
                delay(120L)
                val rawItem = withContext(Dispatchers.IO) {
                    RawCaptureManager.captureDng(
                        context = getApplication(),
                        cameraId = state.capabilities.cameraId,
                        proSettings = state.proSettings
                    )
                }
                if (lifecycleOwner != null && previewView != null) {
                    bindCamera(lifecycleOwner, previewView)
                }
                _uiState.update {
                    it.copy(
                        recentMedia = listOf(rawItem) + it.recentMedia.take(29),
                        selectedGalleryItem = rawItem
                    )
                }
                showToast("تم حفظ RAW DNG (${rawItem.width}×${rawItem.height} • خام حقيقي!)")
                return
            }

            if (state.preferences.shutterSoundEnabled) {
                runCatching { shutterSound?.play(MediaActionSound.SHUTTER_CLICK) }
            }
            vibrateLight()
            _uiState.update { it.copy(isShutterFlashing = true) }
            viewModelScope.launch {
                delay(100L)
                _uiState.update { it.copy(isShutterFlashing = false) }
            }

            val raw = cameraManager.captureFrameBitmap()
            val mirrorFront = state.useFrontCamera && state.preferences.mirrorFrontCamera
            val recipe = state.activeRecipe
            val ratio = state.aspectRatio
            val format = state.preferences.outputFormat
            val saveOrig = state.preferences.saveOriginalCopy

            _uiState.update {
                it.copy(
                    isFrontFlashScreenActive = false,
                    captureStatusAr = if (recipe.isPurePassthrough) "جاري الحفظ بأقصى دقة..." else "جاري التحميض السينمائي (${recipe.presetNameAr})..."
                )
            }

            val savedItem = withContext(Dispatchers.Default) {
                val oriented = MediaStorageHelper.rotateAndMirrorBitmap(raw.bitmap, raw.rotationDegrees, mirrorFront)

                if (saveOrig && !recipe.isPurePassthrough) {
                    MediaStorageHelper.saveBitmapToGallery(
                        context = getApplication(),
                        bitmap = oriented,
                        format = format,
                        appliedSummaryAr = "أصل خام بدون تعديل",
                        suffix = "ORIG"
                    )
                }

                val graded = ImageEnhancer.enhanceBitmap(oriented, recipe, ratio)
                if (graded !== oriented) oriented.recycle()

                val saved = MediaStorageHelper.saveBitmapToGallery(
                    context = getApplication(),
                    bitmap = graded,
                    format = format,
                    appliedSummaryAr = recipe.summaryAr,
                    suffix = if (recipe.isPurePassthrough) "PURE" else "CINE"
                )
                graded.recycle()
                saved
            }

            if (savedItem != null) {
                _uiState.update {
                    it.copy(
                        recentMedia = listOf(savedItem) + it.recentMedia.take(29),
                        selectedGalleryItem = savedItem
                    )
                }
                showToast("تم الحفظ (${savedItem.width}×${savedItem.height} • ${String.format("%.1f", savedItem.megapixels)} MP)")
            } else {
                showToast("تعذر حفظ الصورة في المعرض")
            }
        } catch (e: Exception) {
            if (lifecycleOwner != null && previewView != null && state.preferences.captureRawDng) {
                bindCamera(lifecycleOwner, previewView)
            }
            showToast("فشل الالتقاط: ${e.localizedMessage ?: "حاول مرة أخرى"}")
        } finally {
            _uiState.update {
                it.copy(
                    isCapturing = false,
                    isFrontFlashScreenActive = false,
                    isShutterFlashing = false,
                    captureStatusAr = null
                )
            }
        }
    }

    /**
     * Re-grades any gallery photo into a chosen Leica / Cinema film look!
     */
    fun reGradePhotoWithPreset(item: CapturedMediaItem, presetId: String) {
        if (item.isRawDng) {
            showToast("ملفات DNG تُعدَّل عبر Lightroom أو Snapseed للحفاظ على 16-bit")
            return
        }
        viewModelScope.launch {
            val preset = LutPresets.byId(presetId)
            _uiState.update { it.copy(captureStatusAr = "جاري تحميض الفيلم: ${preset.nameAr}...") }
            val saved = withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                val src = resolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: return@withContext null
                val recipe = ImageEnhancer.resolveRecipe(
                    mode = CameraMode.CINEMA,
                    settings = _uiState.value.enhancements.copy(presetId = presetId, presetIntensity = 0.90f)
                )
                val graded = ImageEnhancer.enhanceBitmap(src, recipe, AspectRatioMode.RATIO_4_3)
                if (graded !== src) src.recycle()
                val res = MediaStorageHelper.saveBitmapToGallery(
                    context = getApplication(),
                    bitmap = graded,
                    format = _uiState.value.preferences.outputFormat,
                    appliedSummaryAr = "تحميض • ${recipe.summaryAr}",
                    suffix = "GRADE"
                )
                graded.recycle()
                res
            }
            _uiState.update { it.copy(captureStatusAr = null) }
            if (saved != null) {
                _uiState.update {
                    it.copy(
                        recentMedia = listOf(saved) + it.recentMedia,
                        selectedGalleryItem = saved
                    )
                }
                showToast("تم حفظ نسخة «${preset.nameAr}»!")
            } else {
                showToast("تعذر معالجة الصورة")
            }
        }
    }

    fun deleteGalleryItem(item: CapturedMediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = MediaStorageHelper.deleteMedia(getApplication(), item.uri)
            if (ok) {
                val remaining = _uiState.value.recentMedia.filterNot { it.uri == item.uri }
                _uiState.update {
                    it.copy(
                        recentMedia = remaining,
                        selectedGalleryItem = remaining.firstOrNull(),
                        isGalleryOpen = remaining.isNotEmpty()
                    )
                }
                showToast("تم حذف الصورة")
            }
        }
    }

    fun refreshGallery() {
        viewModelScope.launch {
            val items = MediaStorageHelper.loadRecentLumaPhotos(getApplication())
            _uiState.update { state ->
                state.copy(
                    recentMedia = items,
                    selectedGalleryItem = state.selectedGalleryItem ?: items.firstOrNull()
                )
            }
        }
    }

    private fun startRecordingTimer() {
        recordingTimerJob?.cancel()
        recordingTimerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                if (!_uiState.value.isVideoPaused) {
                    _uiState.update { it.copy(recordingElapsedSeconds = it.recordingElapsedSeconds + 1) }
                }
            }
        }
    }

    private fun stopRecordingTimer() {
        recordingTimerJob?.cancel()
        recordingTimerJob = null
    }

    private fun vibrateLight() {
        if (!_uiState.value.preferences.hapticsEnabled) return
        runCatching {
            val ctx = getApplication<Application>()
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (ctx.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(android.content.Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = msg) }
        toastJob = viewModelScope.launch {
            delay(2400L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        horizonSensor.stop()
        cameraManager.release()
        runCatching { shutterSound?.release() }
    }
}
