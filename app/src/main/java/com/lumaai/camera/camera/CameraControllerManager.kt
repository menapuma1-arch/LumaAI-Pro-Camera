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
import com.lumaai.camera.data.CameraLensOption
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
 * Cinema-grade CameraX + Camera2 Interop + Hardware Extensions controller.
 * Optimized for Poco F5 Pro (OV64B 64MP OIS) and flagship Android sensors:
 * - Forces Optical Image Stabilization (OIS) ON for tack-sharp handheld shots
 * - Enables TONEMAP_MODE_HIGH_QUALITY, SHADING_MODE_HIGH_QUALITY, EDGE_MODE_HIGH_QUALITY, NR_HIGH_QUALITY
 * - Uses native hardware HDR / Night / Bokeh Extensions when supported (ZERO unaligned fake CPU burst soup!)
 * - Supports cinema highlight-protection AE metering bias (-0.3 EV default)
 * - Exposes full Camera2 manual controls + real RAW/DNG handoff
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

    @Volatile
    var currentCapabilities: DeviceCameraCapabilities = DeviceCameraCapabilities()
        private set

    suspend fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        useFrontCamera: Boolean,
        mode: CameraMode,
        aspectRatioMode: AspectRatioMode,
        flashMode: FlashMode,
        proSettings: ProManualSettings,
        prefs: UserPreferences,
        cinemaMeterBiasEv: Float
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

        val caps = queryCapabilities(provider, extMgr, baseSelector)
        currentCapabilities = caps
        onCapabilitiesUpdated(caps)

        // Leverage device OEM's real hardware HDR / Night / Bokeh Extensions when available!
        val desiredExtension = when {
            !prefs.preferHardwareExtensions || mode == CameraMode.PRO || mode == CameraMode.VIDEO -> ExtensionMode.NONE
            mode == CameraMode.NIGHT && caps.supportsNightExtension -> ExtensionMode.NIGHT
            mode == CameraMode.PORTRAIT && caps.supportsBokehExtension -> ExtensionMode.BOKEH
            (mode == CameraMode.CINEMA || mode == CameraMode.PHOTO) && caps.supportsHdrExtension -> ExtensionMode.HDR
            mode == CameraMode.CINEMA && caps.supportsAutoExtension -> ExtensionMode.AUTO
            else -> ExtensionMode.NONE
        }

        val effectiveSelector = if (desiredExtension != ExtensionMode.NONE && extMgr != null) {
            runCatching { extMgr.getExtensionEnabledCameraSelector(baseSelector, desiredExtension) }
                .getOrDefault(baseSelector)
        } else {
            baseSelector
        }

        // Capture full 4:3 sensor resolution (then cleanly crop if 2.39:1 / 16:9 / 1:1 is chosen)
        val camAspectRatio = if (aspectRatioMode == AspectRatioMode.RATIO_16_9 && mode == CameraMode.VIDEO) {
            AspectRatio.RATIO_16_9
        } else {
            AspectRatio.RATIO_4_3
        }

        val previewResSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy(camAspectRatio, AspectRatioStrategy.FALLBACK_RULE_AUTO))
            .build()

        val preview = Preview.Builder()
            .setResolutionSelector(previewResSelector)
            .build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
        previewUseCase = preview

        val targetSize: Size? = caps.supportedPhotoSizes.getOrNull(prefs.selectedResolutionIndex)
            ?: caps.maxPhotoSize

        val captureResSelector = if (targetSize != null) {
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

        if (desiredExtension == ExtensionMode.NONE) {
            applyCamera2HighQualityOptions(captureBuilder, proSettings, caps.supportsOis)
        }

        val capture = captureBuilder.build()
        imageCapture = capture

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
            camera.cameraControl.enableTorch(flashMode == FlashMode.TORCH)

            camera.cameraInfo.zoomState.observe(lifecycleOwner) { state ->
                onZoomStateChanged(state.zoomRatio, state.minZoomRatio, state.maxZoomRatio)
            }

            if (desiredExtension == ExtensionMode.NONE) {
                applyLiveProSettings(proSettings)
            }

            // Apply cinema highlight-protection AE metering bias (keeps skies & neon intact on Xiaomi/Poco!)
            if (mode == CameraMode.CINEMA || mode == CameraMode.NIGHT || mode == CameraMode.PORTRAIT) {
                setExposureEv(cinemaMeterBiasEv)
            } else {
                setExposureEv(0f)
            }
        } catch (exc: Exception) {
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
                if (mode == CameraMode.CINEMA) setExposureEv(cinemaMeterBiasEv)
            } catch (inner: Exception) {
                onErrorMessage("تعذر تشغيل الكاميرا: ${inner.localizedMessage ?: "خطأ غير معروف"}")
            }
        }
    }

    fun unbindAllForRawCapture() {
        runCatching { cameraProvider?.unbindAll() }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun applyCamera2HighQualityOptions(
        builder: ImageCapture.Builder,
        pro: ProManualSettings,
        supportsOis: Boolean
    ) {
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
        ext.setCaptureRequestOption(
            CaptureRequest.SHADING_MODE,
            CaptureRequest.SHADING_MODE_HIGH_QUALITY
        )
        ext.setCaptureRequestOption(
            CaptureRequest.TONEMAP_MODE,
            CaptureRequest.TONEMAP_MODE_HIGH_QUALITY
        )
        if (supportsOis) {
            ext.setCaptureRequestOption(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (pro.opticalStabilizationOn) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
        }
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

            setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, pro.aeLocked)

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

            val awbMode = when (pro.whiteBalancePreset) {
                WhiteBalancePreset.AUTO -> CaptureRequest.CONTROL_AWB_MODE_AUTO
                WhiteBalancePreset.DAYLIGHT -> CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT
                WhiteBalancePreset.CLOUDY -> CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT
                WhiteBalancePreset.SHADE -> CaptureRequest.CONTROL_AWB_MODE_SHADE
                WhiteBalancePreset.INCANDESCENT -> CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT
                WhiteBalancePreset.FLUORESCENT -> CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT
            }
            setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, awbMode)

            if (currentCapabilities.supportsOis) {
                setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    if (pro.opticalStabilizationOn) CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                    else CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_OFF
                )
            }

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

    fun setExposureEv(evStops: Float) {
        val cam = currentCamera ?: return
        val expState = cam.cameraInfo.exposureState
        val range = expState.exposureCompensationRange
        val step = expState.exposureCompensationStep.toFloat()
        if (range.lower == 0 && range.upper == 0 || step <= 0f) return
        val index = (evStops / step).toInt().coerceIn(range.lower, range.upper)
        cam.cameraControl.setExposureCompensationIndex(index)
    }

    fun focusAtPoint(previewView: PreviewView, x: Float, y: Float) {
        val cam = currentCamera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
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
            put(MediaStore.Video.Media.DISPLAY_NAME, "LUMA_CINE_${ts}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/LumaAI Cinema")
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
            val isoRange = if (isoAndroid != null) isoAndroid.lower..isoAndroid.upper else 50..3200

            val expAndroid = cam2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            val expRange = if (expAndroid != null) expAndroid.lower..expAndroid.upper else 100_000L..1_000_000_000L

            val minFocus = cam2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val capsArr = cam2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            val supportsRaw = capsArr?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true

            val oisModes = cam2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            val supportsOis = oisModes?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true

            val focals = cam2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.toList().orEmpty()

            // Discover available lens options
            val lenses = provider.availableCameraInfos.mapNotNull { cInfo ->
                val c2 = Camera2CameraInfo.from(cInfo)
                val facing = c2.getCameraCharacteristic(CameraCharacteristics.LENS_FACING)
                val fl = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 0f
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    CameraLensOption(c2.cameraId, String.format("%.1fmm", fl), fl, isFront = false)
                } else null
            }

            val zoomState = info.zoomState.value
            val minZoom = zoomState?.minZoomRatio ?: 1f
            val maxZoom = zoomState?.maxZoomRatio ?: 8f

            DeviceCameraCapabilities(
                cameraId = camId,
                hardwareLevel = hwLevel,
                maxPhotoSize = maxSize,
                maxMegapixels = maxMp,
                supportedPhotoSizes = sizes,
                availableLenses = lenses,
                isoRange = isoRange,
                exposureTimeRangeNanos = expRange,
                minFocusDistance = minFocus,
                supportsRaw = supportsRaw,
                supportsOis = supportsOis,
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
