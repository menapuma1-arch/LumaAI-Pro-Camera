package com.lumaai.camera.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaActionSound
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.lumaai.camera.camera.CameraControllerManager
import com.lumaai.camera.data.AiAnalysisState
import com.lumaai.camera.data.AspectRatioMode
import com.lumaai.camera.data.CameraMode
import com.lumaai.camera.data.CapturedMediaItem
import com.lumaai.camera.data.DeviceCameraCapabilities
import com.lumaai.camera.data.EnhancementSettings
import com.lumaai.camera.data.FlashMode
import com.lumaai.camera.data.GridType
import com.lumaai.camera.data.PanelTab
import com.lumaai.camera.data.ProManualSettings
import com.lumaai.camera.data.SettingsRepository
import com.lumaai.camera.data.UserPreferences
import com.lumaai.camera.processing.EffectiveRecipe
import com.lumaai.camera.processing.ImageEnhancer
import com.lumaai.camera.processing.MultiFrameMerger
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
    val mode: CameraMode = CameraMode.AI_AUTO,
    val useFrontCamera: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
    val aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_4_3,
    val timerSeconds: Int = 0, // 0, 3, 5, 10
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
    val exposureCompNormalized: Float = 0f,
    val rollAngleDeg: Float = 0f,
    val isControlsDrawerOpen: Boolean = false,
    val activePanelTab: PanelTab = PanelTab.AI_ENGINE,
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
        get() = ImageEnhancer.resolveRecipe(mode, enhancements, aiState)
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
        onAiAnalysis = { ai ->
            _uiState.update { it.copy(aiState = ai) }
        },
        onCapabilitiesUpdated = { caps ->
            _uiState.update { it.copy(capabilities = caps) }
        },
        onZoomStateChanged = { cur, min, max ->
            _uiState.update { it.copy(zoomRatio = cur, minZoom = min, maxZoom = max) }
        },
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
            _uiState.update { it.copy(preferences = prefs, enhancements = enh) }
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
                prefs = state.preferences
            )
        }
    }

    fun setMode(mode: CameraMode, lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        if (_uiState.value.isRecordingVideo) return
        _uiState.update {
            val nextEnh = when (mode) {
                CameraMode.NIGHT -> it.enhancements.copy(multiFrameCount = if (it.enhancements.multiFrameCount < 3) 3 else it.enhancements.multiFrameCount)
                CameraMode.AI_AUTO -> it.enhancements.copy(aiAutoEnabled = true)
                else -> it.enhancements
            }
            it.copy(
                mode = mode,
                enhancements = nextEnh,
                activePanelTab = when (mode) {
                    CameraMode.PRO -> PanelTab.MANUAL
                    CameraMode.PORTRAIT -> PanelTab.AI_ENGINE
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
            AspectRatioMode.RATIO_16_9 -> AspectRatioMode.RATIO_1_1
            AspectRatioMode.RATIO_1_1 -> AspectRatioMode.RATIO_4_3
        }
        _uiState.update { it.copy(aspectRatio = next) }
        bindCamera(lifecycleOwner, previewView)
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

    fun toggleAiAuto() {
        updateEnhancements { it.copy(aiAutoEnabled = !it.aiAutoEnabled) }
        val enabled = _uiState.value.enhancements.aiAutoEnabled
        showToast(if (enabled) "تم تفعيل الذكاء الاصطناعي المباشر" else "تم إيقاف التحسين التلقائي")
    }

    fun setZoom(ratio: Float) {
        val s = _uiState.value
        val clamped = ratio.coerceIn(s.minZoom, s.maxZoom)
        cameraManager.setZoomRatio(clamped)
    }

    fun setExposureComp(normalized: Float) {
        val clamped = normalized.coerceIn(-1f, 1f)
        _uiState.update { it.copy(exposureCompNormalized = clamped) }
        cameraManager.setExposureCompensation(clamped)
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
    }

    fun resetToneAdjustments() {
        updateEnhancements {
            it.copy(
                presetId = "natural",
                presetIntensity = 0.85f,
                exposure = 0f,
                contrast = 0f,
                saturation = 0f,
                vibrance = 0f,
                warmth = 0f,
                tint = 0f,
                highlights = 0f,
                shadows = 0f,
                vignette = 0f
            )
        }
        showToast("تم إعادة ضبط الألوان والإضاءة")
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

    fun triggerCapture(hasAudioPermission: Boolean) {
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
            executePhotoCapture()
        }
    }

    fun togglePauseVideo() {
        val paused = _uiState.value.isVideoPaused
        cameraManager.togglePauseVideo(paused)
        _uiState.update { it.copy(isVideoPaused = !paused) }
    }

    private suspend fun executePhotoCapture() {
        val state = _uiState.value
        val frameCount = if (state.mode == CameraMode.NIGHT) {
            state.enhancements.multiFrameCount.coerceAtLeast(3)
        } else {
            state.enhancements.multiFrameCount
        }.coerceIn(1, 5)

        val useFrontScreenFlash = state.useFrontCamera &&
            state.preferences.frontScreenFlash &&
            (state.flashMode == FlashMode.ON || (state.flashMode == FlashMode.AUTO && state.aiState.avgLuminance < 0.25f))

        _uiState.update {
            it.copy(
                isCapturing = true,
                isFrontFlashScreenActive = useFrontScreenFlash,
                captureStatusAr = if (frameCount > 1) "جاري التقاط $frameCount إطارات..." else "جاري الالتقاط..."
            )
        }

        if (useFrontScreenFlash) delay(160L)

        try {
            val frames = mutableListOf<Bitmap>()
            val mirrorFront = state.useFrontCamera && state.preferences.mirrorFrontCamera

            for (i in 0 until frameCount) {
                if (frameCount > 1) {
                    _uiState.update { it.copy(captureStatusAr = "إطار ${i + 1} من $frameCount...") }
                }
                if (state.preferences.shutterSoundEnabled && i == 0) {
                    runCatching { shutterSound?.play(MediaActionSound.SHUTTER_CLICK) }
                }
                if (i == 0) {
                    vibrateLight()
                    _uiState.update { it.copy(isShutterFlashing = true) }
                    viewModelScope.launch {
                        delay(110L)
                        _uiState.update { it.copy(isShutterFlashing = false) }
                    }
                }
                val raw = cameraManager.captureFrameBitmap()
                val oriented = withContext(Dispatchers.Default) {
                    MediaStorageHelper.rotateAndMirrorBitmap(raw.bitmap, raw.rotationDegrees, mirrorFront)
                }
                frames += oriented
            }

            _uiState.update { it.copy(isFrontFlashScreenActive = false, captureStatusAr = "جاري المعالجة بالذكاء الاصطناعي...") }

            val recipe = state.activeRecipe
            val faces = state.aiState.faces
            val format = state.preferences.outputFormat
            val saveOrig = state.preferences.saveOriginalCopy

            val savedItem = withContext(Dispatchers.Default) {
                val merged = if (frames.size > 1) {
                    val m = MultiFrameMerger.mergeFrames(frames)
                    frames.forEach { if (it !== m) it.recycle() }
                    m
                } else {
                    frames.first()
                }

                // Crop if user chose 1:1 square
                val cropped = if (state.aspectRatio == AspectRatioMode.RATIO_1_1 && merged.width != merged.height) {
                    val side = minOf(merged.width, merged.height)
                    val x = (merged.width - side) / 2
                    val y = (merged.height - side) / 2
                    val c = Bitmap.createBitmap(merged, x, y, side, side)
                    merged.recycle()
                    c
                } else {
                    merged
                }

                if (saveOrig) {
                    MediaStorageHelper.saveBitmapToGallery(
                        context = getApplication(),
                        bitmap = cropped,
                        format = format,
                        appliedSummaryAr = "أصل خام بدون تعديل",
                        suffix = "ORIG"
                    )
                }

                val enhanced = ImageEnhancer.enhanceBitmap(cropped, recipe, faces)
                if (enhanced !== cropped) cropped.recycle()

                val saved = MediaStorageHelper.saveBitmapToGallery(
                    context = getApplication(),
                    bitmap = enhanced,
                    format = format,
                    appliedSummaryAr = recipe.summaryAr,
                    suffix = "AI"
                )
                enhanced.recycle()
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
     * Re-applies current AI Enhancement / Preset recipe onto an already captured photo from the in-app gallery.
     */
    fun reEnhancePhoto(item: CapturedMediaItem) {
        viewModelScope.launch {
            _uiState.update { it.copy(captureStatusAr = "جاري إعادة تحسين الصورة...") }
            val saved = withContext(Dispatchers.IO) {
                val resolver = getApplication<Application>().contentResolver
                val src = resolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: return@withContext null
                val recipe = ImageEnhancer.resolveRecipe(_uiState.value.mode, _uiState.value.enhancements, _uiState.value.aiState)
                val enhanced = ImageEnhancer.enhanceBitmap(src, recipe)
                if (enhanced !== src) src.recycle()
                val res = MediaStorageHelper.saveBitmapToGallery(
                    context = getApplication(),
                    bitmap = enhanced,
                    format = _uiState.value.preferences.outputFormat,
                    appliedSummaryAr = "إعادة تحسين • ${recipe.summaryAr}",
                    suffix = "RE"
                )
                enhanced.recycle()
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
                showToast("تم حفظ النسخة المحسنة الجديدة!")
            } else {
                showToast("تعذر إعادة معالجة الصورة")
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
            delay(2300L)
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
