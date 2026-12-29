package com.lumaai.camera.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.DngCreator
import android.hardware.camera2.TotalCaptureResult
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Size
import com.lumaai.camera.data.CapturedMediaItem
import com.lumaai.camera.data.ProManualSettings
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Genuine Camera2 RAW_SENSOR -> .DNG capture engine.
 * Works on Poco F5 Pro (OV64B LEVEL_3/RAW) and any Android device advertising
 * REQUEST_AVAILABLE_CAPABILITIES_RAW. Saves untouched linear sensor data into DCIM/LumaAI RAW.
 */
object RawCaptureManager {

    @SuppressLint("MissingPermission")
    suspend fun captureDng(
        context: Context,
        cameraId: String,
        proSettings: ProManualSettings
    ): CapturedMediaItem = withTimeout(12_000L) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val characteristics = manager.getCameraCharacteristics(cameraId)
        val caps = characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        if (caps == null || !caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)) {
            throw IllegalStateException("هذه العدسة لا تدعم التصوير الخام RAW/DNG")
        }

        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?: throw IllegalStateException("تعذر قراءة أحجام الحساس")
        val rawSize: Size = map.getOutputSizes(ImageFormat.RAW_SENSOR)
            ?.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: throw IllegalStateException("لا يوجد حجم RAW متاح")

        val bgThread = HandlerThread("LumaRawCapture").apply { start() }
        val bgHandler = Handler(bgThread.looper)

        var cameraDevice: CameraDevice? = null
        var imageReader: ImageReader? = null

        try {
            imageReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2)

            val resultPair = suspendCancellableCoroutine<Pair<Image, TotalCaptureResult>> { cont ->
                var capturedImage: Image? = null
                var captureResult: TotalCaptureResult? = null

                fun tryComplete() {
                    val img = capturedImage
                    val res = captureResult
                    if (img != null && res != null && cont.isActive) {
                        cont.resume(img to res)
                    }
                }

                imageReader.setOnImageAvailableListener({ reader ->
                    val img = reader.acquireLatestImage()
                    if (img != null) {
                        capturedImage = img
                        tryComplete()
                    }
                }, bgHandler)

                manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        cameraDevice = camera
                        try {
                            val surfaces = listOf(imageReader.surface)
                            @Suppress("DEPRECATION")
                            camera.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(session: CameraCaptureSession) {
                                    try {
                                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                            addTarget(imageReader.surface)
                                            set(CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE, CaptureRequest.STATISTICS_LENS_SHADING_MAP_MODE_ON)
                                            if (proSettings.opticalStabilizationOn) {
                                                set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)
                                            }
                                            if (!proSettings.isoAuto || !proSettings.shutterAuto) {
                                                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                                                set(CaptureRequest.SENSOR_SENSITIVITY, proSettings.isoValue)
                                                set(CaptureRequest.SENSOR_EXPOSURE_TIME, proSettings.shutterNanos)
                                            } else {
                                                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                            }
                                            if (!proSettings.focusAuto) {
                                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                                                set(CaptureRequest.LENS_FOCUS_DISTANCE, proSettings.focusDistance)
                                            }
                                        }.build()

                                        session.capture(req, object : CameraCaptureSession.CaptureCallback() {
                                            override fun onCaptureCompleted(
                                                session: CameraCaptureSession,
                                                request: CaptureRequest,
                                                result: TotalCaptureResult
                                            ) {
                                                captureResult = result
                                                tryComplete()
                                            }
                                        }, bgHandler)
                                    } catch (e: Exception) {
                                        if (cont.isActive) cont.resumeWithException(e)
                                    }
                                }

                                override fun onConfigureFailed(session: CameraCaptureSession) {
                                    if (cont.isActive) cont.resumeWithException(IllegalStateException("فشل تهيئة جلسة RAW"))
                                }
                            }, bgHandler)
                        } catch (e: Exception) {
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        if (cont.isActive) cont.resumeWithException(IllegalStateException("انقطع اتصال الكاميرا"))
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        if (cont.isActive) cont.resumeWithException(IllegalStateException("خطأ Camera2 RAW ($error)"))
                    }
                }, bgHandler)
            }

            val (rawImage, totalResult) = resultPair
            try {
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "LUMA_RAW_${ts}.dng")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/LumaAI RAW")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("تعذر إنشاء ملف DNG")

                resolver.openOutputStream(uri)?.use { out ->
                    DngCreator(characteristics, totalResult).use { dngCreator ->
                        dngCreator.writeImage(out, rawImage)
                    }
                } ?: throw IllegalStateException("تعذر الكتابة إلى ملف DNG")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(uri, done, null, null)
                }

                val sizeBytes = runCatching {
                    resolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getLong(0) else 0L
                    } ?: 0L
                }.getOrDefault(0L)

                CapturedMediaItem(
                    uri = uri,
                    isVideo = false,
                    isRawDng = true,
                    width = rawSize.width,
                    height = rawSize.height,
                    fileSizeBytes = sizeBytes,
                    appliedSummaryAr = "خام 100% (Adobe DNG RAW)"
                )
            } finally {
                rawImage.close()
            }
        } finally {
            runCatching { cameraDevice?.close() }
            runCatching { imageReader?.close() }
            runCatching { bgThread.quitSafely() }
        }
    }
}
