package com.lumaai.camera.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.lumaai.camera.ai.LiveAiAnalyzer
import com.lumaai.camera.data.AiAnalysisState
import com.lumaai.camera.data.AspectRatioMode
import com.lumaai.camera.data.CameraMode
import com.lumaai.camera.data.DeviceCameraCapabilities
import com.lumaai.camera.data.FlashMode
import com.lumaai.camera.data.ProManualSettings
import com.lumaai.camera.data.UserPreferences
import com.lumaai.camera.data.VideoQualityMode
import com.lumaai.camera.data.WhiteBalancePreset
import kotlinx.coroutines.suspendCancellableCoroutine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class RawCapturedFrame(
    val bitmap: Bitmap,
    val rotationDegrees: Int
)

/**
 * High-resolution CameraX + Camera2 Interop + Vendor Extensions controller.
 * - Selects maximum supported sensor resolution automatically
 * - Applies real Camera2 manual ISO, shutter speed, focus distance, white balance, edge & NR modes
 * - Activates hardware vendor Extensions (HDR / Night / Bokeh / Face Retouch) when supported
 * - Captures single or multi-frame bursts as decoded Bitmaps for DSP/AI enhancement
 * - Supports 4K/1080p/720p video recording with stabilization and pause/resume
 */
class CameraControllerManager(
    private val context: Context,
    private val onAiAnalysis: (AiAnalysisState) -> Unit,
    private val onCapabilitiesUpdated: (DeviceCameraCapabilities) -> Unit,
    private val onZoomStateChanged: (Float, Float, Float) -> Unit,
    private val onErrorMessage: (String) -> Unit
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var currentCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var previewUseCase: Preview? = null
    private var liveAiAnalyzer: LiveAiAnalyzer? = null

    @Volatile
    var isFrontLens: Boolean = false
        private set

    private var currentCapabilities = DeviceCameraCapabilities()

    suspend fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFrontCamera: Boolean,
        mode: CameraMode,
        aspectRatioMode: AspectRatioMode,
        flashMode: FlashMode,
        proSettings: ProManualSettings,
        prefs: UserPreferences
    ) {
        isFrontLens = useFrontCamera
        val provider = cameraProvider ?: getCameraProvider().also { cameraProvider = it }
        val extMgr = extensionsManager ?: runCatching { getExtensionsManager(provider) }.getOrNull().also {
            extensionsManager = it
        }

        val baseSelector = if (useFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        // Inspect real device hardware capabilities first
        val caps = queryCapabilities(provider, extMgr, baseSelector)
        currentCapabilities = caps
        onCapabilitiesUpdated(caps)

        // Pick hardware Extension if supported and enabled (disabled in PRO manual mode so Camera2 controls work cleanly)
        val desiredExtension = when {
            !prefs.preferHardwareExtensions || mode == CameraMode.PRO || mode == CameraMode.VIDEO -> ExtensionMode.NONE
            mode == CameraMode.NIGHT && caps.supportsNightExtension -> ExtensionMode.NIGHT
            mode == CameraMode.PORTRAIT && caps.supportsBokehExtension -> ExtensionMode.BOKEH
            mode == CameraMode.AI_AUTO && caps.supportsHdrExtension -> ExtensionMode.HDR
            mode == CameraMode.AI_AUTO && caps.supportsAutoExtension -> ExtensionMode.AUTO
            else -> ExtensionMode.NONE
        }

        val effectiveSelector = if (desiredExtension != ExtensionMode.NONE && extMgr != null) {
            runCatching { extMgr.getExtensionEnabledCameraSelector(baseSelector, desiredExtension) }
                .getOrDefault(baseSelector)
        } else {
            baseSelector
        }

        val camAspectRatio = when (aspectRatioMode) {
            AspectRatioMode.RATIO_16_9 -> AspectRatio.RATIO_16_9
            else -> AspectRatio.RATIO_4_3 // 4:3 gives maximum full sensor megapixels
        }

        val previewResSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy(camAspectRatio, AspectRatioStrategy.FALLBACK_RULE_AUTO))
            .build()

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(previewResSelector)

        val preview = previewBuilder.build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        previewUseCase = preview

        // Pick maximum supported sensor resolution (or user-selected resolution from Settings)
        val targetSize: Size? = caps.supportedPhotoSizes.getOrNull(prefs.selectedResolutionIndex)
            ?: caps.maxPhotoSize

        val captureResSelector = if (targetSize != null && aspectRatioMode == AspectRatioMode.RATIO_4_3) {
            ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(targetSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                )
                .build()
        } else {
            ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy(camAspectRatio, AspectRatioStrategy.FALLBACK_RULE_AUTO))
                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                .build()
        }

        val captureBuilder = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setJpegQuality(100)
            .setResolutionSelector(captureResSelector)
            .setFlashMode(
                when (flashMode) {
                    FlashMode.ON -> ImageCapture.FLASH_MODE_ON
                    FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
                    else -> ImageCapture.FLASH_MODE_OFF
                }
            )

        // Apply Camera2 Interop high-quality edge/denoise defaults when not using vendor extension
        if (desiredExtension == ExtensionMode.NONE) {
            applyCamera2CaptureOptions(captureBuilder, proSettings)
        }

        val capture = captureBuilder.build()
        imageCapture = capture

        // Live AI Analyzer (YUV_420_888 for ML Kit + Histogram + Metrics)
        liveAiAnalyzer?.close()
        val analyzer = LiveAiAnalyzer(
            isFrontCamera = { isFrontLens },
            onAnalysisUpdate = onAiAnalysis
        )
        liveAiAnalyzer = analyzer

        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                    .build()
            )
            .build()
            .also { it.setAnalyzer(analysisExecutor, analyzer) }
        imageAnalysis = analysis

        // Video capture use case (only bound in VIDEO mode for maximum photo sensor resolution in photo modes)
        val recorderQuality = when (prefs.videoQuality) {
            VideoQualityMode.UHD_4K -> Quality.UHD
            VideoQualityMode.FHD_1080P -> Quality.FHD
            VideoQualityMode.HD_720P -> Quality.HD
        }
        val videoUseCase = if (mode == CameraMode.VIDEO) {
            val recorder = Recorder.Builder()
                .setQualitySelector(
                    QualitySelector.from(recorderQuality, FallbackStrategy.higherQualityOrLowerThan(Quality.FHD))
                )
                .build()
            VideoCapture.withOutput(recorder)
        } else null
        videoCapture = videoUseCase

        try {
            provider.unbindAll()
            val camera = if (videoUseCase != null) {
                provider.bindToLifecycle(lifecycleOwner, effectiveSelector, preview, videoUseCase, analysis)
            } else {
                provider.bindToLifecycle(lifecycleOwner, effectiveSelector, preview, capture, analysis)
            }
            currentCamera = camera

            // Torch state
            camera.cameraControl.enableTorch(flashMode == FlashMode.TORCH)

            // Observe zoom state
            camera.cameraInfo.zoomState.observe(lifecycleOwner) { state ->
                onZoomStateChanged(state.zoomRatio, state.minZoomRatio, state.maxZoomRatio)
            }

            // Apply live Camera2 manual settings
            if (desiredExtension == ExtensionMode.NONE) {
                applyLiveProSettings(proSettings)
            }
        } catch (exc: Exception) {
            // Fallback cleanly to base selector if vendor extension fails on certain OEMs
            try {
                provider.unbindAll()
                val camera = if (videoUseCase != null) {
                    provider.bindToLifecycle(lifecycleOwner, baseSelector, preview, videoUseCase)
                } else {
                    provider.bindToLifecycle(lifecycleOwner, baseSelector, preview, capture, analysis)
                }
                currentCamera = camera
                camera.cameraControl.enableTorch(flashMode == FlashMode.TORCH)
                camera.cameraInfo.zoomState.observe(lifecycleOwner) { state ->
                    onZoomStateChanged(state.zoomRatio, state.minZoomRatio, state.maxZoomRatio)
                }
            } catch (inner: Exception) {
                onErrorMessage("تعذر تشغيل الكاميرا: ${inner.localizedMessage ?: "خطأ غير معروف"}")
            }
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun applyCamera2CaptureOptions(builder: ImageCapture.Builder, pro: ProManualSettings) {
        val ext = Camera2Interop.Extender(builder)
        ext.setCaptureRequestOption(
            CaptureRequest.EDGE_MODE,
            if (pro.hardwareEdgeHighQuality) CaptureRequest.EDGE_MODE_HIGH_QUALITY else CaptureRequest.EDGE_MODE_FAST
        )
        ext.setCaptureRequestOption(
            CaptureRequest.NOISE_REDUCTION_MODE,
            if (pro.hardwareNrHighQuality) CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY else CaptureRequest.NOISE_REDUCTION_MODE_FAST
        )
        ext.setCaptureRequestOption(
            CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,
            CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ext.setCaptureRequestOption(
                CaptureRequest.DISTORTION_CORRECTION_MODE,
                CaptureRequest.DISTORTION_CORRECTION_MODE_HIGH_QUALITY
            )
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyLiveProSettings(pro: ProManualSettings) {
        val cam = currentCamera ?: return
        val cam2Control = Camera2CameraControl.from(cam.cameraControl)
        val options = CaptureRequestOptions.Builder().apply {
            // Auto-exposure vs Manual ISO/Shutter
            if (!pro.isoAuto || !pro.shutterAuto) {
                setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                val safeIso = pro.isoValue.coerceIn(currentCapabilities.isoRange.first, currentCapabilities.isoRange.last)
                val safeShutter = pro.shutterNanos.coerceIn(
                    currentCapabilities.exposureTimeRangeNanos.first,
                    currentCapabilities.exposureTimeRangeNanos.last
                )
                setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, safeIso)
                setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, safeShutter)
            } else {
                setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }

            // AE Lock
            setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, pro.aeLocked)

            // Focus mode
            if (!pro.focusAuto && currentCapabilities.minFocusDistance > 0f) {
                setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    pro.focusDistance.coerceIn(0f, currentCapabilities.minFocusDistance)
                )
            } else {
                setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }

            // White balance
            val awbMode = when (pro.whiteBalancePreset) {
                WhiteBalancePreset.AUTO -> CaptureRequest.CONTROL_AWB_MODE_AUTO
                WhiteBalancePreset.DAYLIGHT -> CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT
                WhiteBalancePreset.CLOUDY -> CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                WhiteBalancePreset.SHADE -> CaptureRequest.CONTROL_AWB_MODE_SHADE
                WhiteBalancePreset.INCANDESCENT -> CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT
                WhiteBalancePreset.FLUORESCENT -> CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT
            }
            setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, awbMode)

            // Hardware image quality flags
            setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                if (pro.hardwareEdgeHighQuality) CaptureRequest.EDGE_MODE_HIGH_QUALITY else CaptureRequest.EDGE_MODE_FAST
            )
            setCaptureRequestOption(
                CaptureRequest.NOISE_REDUCTION_MODE,
                if (pro.hardwareNrHighQuality) CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY else CaptureRequest.NOISE_REDUCTION_MODE_FAST
            )
        }.build()

        runCatching { cam2Control.setCaptureRequestOptions(options) }
    }

    fun setFlashMode(flashMode: FlashMode) {
        imageCapture?.flashMode = when (flashMode) {
            FlashMode.ON -> ImageCapture.FLASH_MODE_ON
            FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
            else -> ImageCapture.FLASH_MODE_OFF
        }
        currentCamera?.cameraControl?.enableTorch(flashMode == FlashMode.TORCH)
    }

    fun setZoomRatio(ratio: Float) {
        currentCamera?.cameraControl?.setZoomRatio(ratio)
    }

    fun setExposureCompensation(evNormalized: Float) {
        val cam = currentCamera ?: return
        val range = cam.cameraInfo.exposureState.exposureCompensationRange
        if (range.lower == 0 && range.upper == 0) return
        val index = if (evNormalized >= 0f) {
            (evNormalized * range.upper).toInt()
        } else {
            (-evNormalized * range.lower).toInt()
        }.coerceIn(range.lower, range.upper)
        cam.cameraControl.setExposureCompensationIndex(index)
    }

    fun focusAtPoint(previewView: PreviewView, x: Float, y: Float) {
        val cam = currentCamera ?: return
        val factory = previewView.meteringPointFactory
        val point = factory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    suspend fun captureFrameBitmap(): RawCapturedFrame = suspendCancellableCoroutine { cont ->
        val cap = imageCapture
        if (cap == null) {
            cont.resumeWithException(IllegalStateException("الكاميرا غير جاهزة"))
            return@suspendCancellableCoroutine
        }
        cap.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val rotation = image.imageInfo.rotationDegrees
                        val buffer = image.planes[0].buffer
                        val bytes = ByteArray(buffer.remaining())
                        buffer.get(bytes)
                        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            ?: throw IllegalStateException("تعذر فك ترميز الصورة")
                        if (cont.isActive) cont.resume(RawCapturedFrame(decoded, rotation))
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    if (cont.isActive) cont.resumeWithException(exception)
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        hasAudioPermission: Boolean,
        onStarted: () -> Unit,
        onFinished: (String?) -> Unit
    ) {
        val vc = videoCapture ?: run {
            onErrorMessage("وضع الفيديو غير جاهز")
            return
        }
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val contentValues = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "LUMA_VID_${ts}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LumaAI Pro")
            }
        }
        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(contentValues).build()

        val pending = vc.output.prepareRecording(context, outputOptions).apply {
            if (hasAudioPermission) withAudioEnabled()
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (event.hasError()) {
                        onErrorMessage("خطأ في تسجيل الفيديو: ${event.cause?.localizedMessage ?: event.error}")
                        onFinished(null)
                    } else {
                        onFinished(event.outputResults.outputUri.toString())
                    }
                }
            }
        }
    }

    fun stopVideoRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    fun togglePauseVideo(currentlyPaused: Boolean) {
        if (currentlyPaused) activeRecording?.resume() else activeRecording?.pause()
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun queryCapabilities(
        provider: ProcessCameraProvider,
        extMgr: ExtensionsManager?,
        selector: CameraSelector
    ): DeviceCameraCapabilities {
        return runCatching {
            val info = selector.filter(provider.availableCameraInfos).firstOrNull() ?: return DeviceCameraCapabilities()
            val cam2Info = Camera2CameraInfo.from(info)
            val camId = cam2Info.cameraId
            val hwLevel = when (cam2Info.getCameraCharacteristic(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3 (احترافي كامل + RAW)"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL (تحكم يدوي كامل)"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED (دعم جزئي)"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY (أساسي)"
                else -> "قياسي"
            }

            val map = cam2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val sizes = map?.getOutputSizes(ImageFormat.JPEG)
                ?.sortedByDescending { it.width.toLong() * it.height.toLong() }
                ?.distinctBy { "${it.width}x${it.height}" }
                ?.take(8)
                .orEmpty()

            val maxSize = sizes.firstOrNull()
            val maxMp = if (maxSize != null) (maxSize.width.toLong() * maxSize.height.toLong()) / 1_000_000f else 0f

            val isoAndroid = cam2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val isoRange = if (isoAndroid != null) isoAndroid.lower..isoAndroid.upper else 100..3200

            val expAndroid = cam2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            val expRange = if (expAndroid != null) expAndroid.lower..expAndroid.upper else 100_000L..1_000_000_000L

            val minFocus = cam2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val capsArr = cam2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            val supportsRaw = capsArr?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true
            val focals = cam2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.toList().orEmpty()

            val zoomState = info.zoomState.value
            val minZoom = zoomState?.minZoomRatio ?: 1f
            val maxZoom = zoomState?.maxZoomRatio ?: 8f

            DeviceCameraCapabilities(
                cameraId = camId,
                hardwareLevel = hwLevel,
                maxPhotoSize = maxSize,
                maxMegapixels = maxMp,
                supportedPhotoSizes = sizes,
                isoRange = isoRange,
                exposureTimeRangeNanos = expRange,
                minFocusDistance = minFocus,
                supportsRaw = supportsRaw,
                supportsHdrExtension = extMgr?.isExtensionAvailable(selector, ExtensionMode.HDR) == true,
                supportsNightExtension = extMgr?.isExtensionAvailable(selector, ExtensionMode.NIGHT) == true,
                supportsBokehExtension = extMgr?.isExtensionAvailable(selector, ExtensionMode.BOKEH) == true,
                supportsFaceRetouchExtension = extMgr?.isExtensionAvailable(selector, ExtensionMode.FACE_RETOUCH) == true,
                supportsAutoExtension = extMgr?.isExtensionAvailable(selector, ExtensionMode.AUTO) == true,
                minZoom = minZoom,
                maxZoom = maxZoom,
                sensorFocalLengths = focals
            )
        }.getOrDefault(DeviceCameraCapabilities())
    }

    private suspend fun getCameraProvider(): ProcessCameraProvider = suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                try {
                    cont.resume(future.get())
                } catch (e: Exception) {
                    cont.resumeWithException(e)
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    private suspend fun getExtensionsManager(provider: ProcessCameraProvider): ExtensionsManager =
        suspendCancellableCoroutine { cont ->
            val future = ExtensionsManager.getInstanceAsync(context, provider)
            future.addListener(
                {
                    try {
                        cont.resume(future.get())
                    } catch (e: Exception) {
                        cont.resumeWithException(e)
                    }
                },
                ContextCompat.getMainExecutor(context)
            )
        }

    fun release() {
        runCatching { activeRecording?.stop() }
        liveAiAnalyzer?.close()
        runCatching { cameraProvider?.unbindAll() }
        analysisExecutor.shutdown()
        captureExecutor.shutdown()
    }
}
