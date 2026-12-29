package com.lumaai.camera.ai

import android.annotation.SuppressLint
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.lumaai.camera.data.AiAnalysisState
import com.lumaai.camera.data.DetectedFaceBox
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Real-time on-device AI frame analyzer combining:
 * 1) Fast YUV plane luminance, dynamic range, histogram, color-cast & Laplacian-style sharpness scoring
 * 2) Google ML Kit Face Detection (bounding boxes, smile & eyes-open probabilities)
 * 3) Google ML Kit Image Labeling (semantic scene classification)
 */
class LiveAiAnalyzer(
    private val isFrontCamera: () -> Boolean,
    private val onAnalysisUpdate: (AiAnalysisState) -> Unit
) : ImageAnalysis.Analyzer {

    private val faceDetector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.12f)
            .build()
        FaceDetection.getClient(options)
    }

    private val imageLabeler by lazy {
        val options = ImageLabelerOptions.Builder()
            .setConfidenceThreshold(0.55f)
            .build()
        ImageLabeling.getClient(options)
    }

    private val mlBusy = AtomicBoolean(false)
    private var lastAnalyzeMs = 0L
    private var lastMlMs = 0L

    @Volatile
    private var cachedFaces: List<DetectedFaceBox> = emptyList()

    @Volatile
    private var cachedLabels: List<String> = emptyList()

    private var smoothedLuminance = 0.5f

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        // Run lightweight metrics ~8-10 Hz so CPU stays cool and battery stays happy
        if (now - lastAnalyzeMs < 110L) {
            imageProxy.close()
            return
        }
        lastAnalyzeMs = now

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val yPlane = imageProxy.planes.getOrNull(0)
        val uPlane = imageProxy.planes.getOrNull(1)
        val vPlane = imageProxy.planes.getOrNull(2)

        val metrics = if (yPlane != null) {
            computeYuvMetrics(
                width = imageProxy.width,
                height = imageProxy.height,
                yBuffer = yPlane.buffer,
                yRowStride = yPlane.rowStride,
                yPixelStride = yPlane.pixelStride,
                uBuffer = uPlane?.buffer,
                uRowStride = uPlane?.rowStride ?: 0,
                uPixelStride = uPlane?.pixelStride ?: 1,
                vBuffer = vPlane?.buffer,
                vRowStride = vPlane?.rowStride ?: 0,
                vPixelStride = vPlane?.pixelStride ?: 1
            )
        } else {
            YuvStats(0.5f, 0.5f, 0f, 0f, 0f, 0.5f, FloatArray(32))
        }

        smoothedLuminance = smoothedLuminance * 0.72f + metrics.avgLuma * 0.28f

        val decision = SceneDecisionEngine.evaluate(
            SceneFrameMetrics(
                avgLuminance = smoothedLuminance,
                dynamicRange = metrics.dynamicRange,
                shadowClipRatio = metrics.shadowClip,
                highlightClipRatio = metrics.highlightClip,
                colorCastWarmth = metrics.colorCastWarmth,
                sharpnessScore = metrics.sharpness,
                faceCount = cachedFaces.size,
                labels = cachedLabels
            )
        )

        onAnalysisUpdate(
            AiAnalysisState(
                sceneType = decision.sceneType,
                confidence = decision.confidence,
                tipAr = decision.tipAr,
                detectedLabels = cachedLabels,
                faceCount = cachedFaces.size,
                faces = cachedFaces,
                avgLuminance = smoothedLuminance,
                dynamicRange = metrics.dynamicRange,
                shadowClipRatio = metrics.shadowClip,
                highlightClipRatio = metrics.highlightClip,
                colorCastWarmth = metrics.colorCastWarmth,
                sharpnessScore = metrics.sharpness,
                recommendedExposureDelta = decision.exposureDelta,
                recommendedShadowLift = decision.shadowLift,
                recommendedDenoise = decision.denoise,
                recommendedSharpness = decision.sharpness,
                recommendedWarmthDelta = decision.warmthDelta,
                histogram = metrics.histogram
            )
        )

        // Throttle ML Kit inference to ~2.5 Hz when idle
        if (now - lastMlMs >= 380L && mlBusy.compareAndSet(false, true)) {
            lastMlMs = now
            val rotation = imageProxy.imageInfo.rotationDegrees
            val inputImage = try {
                InputImage.fromMediaImage(mediaImage, rotation)
            } catch (_: Throwable) {
                mlBusy.set(false)
                imageProxy.close()
                return
            }

            val imgWidth = if (rotation == 90 || rotation == 270) imageProxy.height.toFloat() else imageProxy.width.toFloat()
            val imgHeight = if (rotation == 90 || rotation == 270) imageProxy.width.toFloat() else imageProxy.height.toFloat()
            val mirrored = isFrontCamera()

            val faceTask = faceDetector.process(inputImage)
            val labelTask = imageLabeler.process(inputImage)

            faceTask.addOnSuccessListener { faces ->
                cachedFaces = faces.mapNotNull { face ->
                    val b = face.boundingBox
                    if (imgWidth <= 0f || imgHeight <= 0f) return@mapNotNull null
                    val rawLeft = (b.left / imgWidth).coerceIn(0f, 1f)
                    val rawRight = (b.right / imgWidth).coerceIn(0f, 1f)
                    val left = if (mirrored) 1f - rawRight else rawLeft
                    val right = if (mirrored) 1f - rawLeft else rawRight
                    DetectedFaceBox(
                        normalizedLeft = left,
                        normalizedTop = (b.top / imgHeight).coerceIn(0f, 1f),
                        normalizedRight = right,
                        normalizedBottom = (b.bottom / imgHeight).coerceIn(0f, 1f),
                        smilingProbability = face.smilingProbability,
                        leftEyeOpenProb = face.leftEyeOpenProbability,
                        rightEyeOpenProb = face.rightEyeOpenProbability
                    )
                }
            }

            labelTask.addOnSuccessListener { labels ->
                cachedLabels = labels.take(4).map { it.text }
            }

            // Close ImageProxy only after both ML Kit tasks complete
            com.google.android.gms.tasks.Tasks.whenAllComplete(faceTask, labelTask)
                .addOnCompleteListener {
                    mlBusy.set(false)
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }

    fun close() {
        runCatching { faceDetector.close() }
        runCatching { imageLabeler.close() }
    }

    private data class YuvStats(
        val avgLuma: Float,
        val dynamicRange: Float,
        val shadowClip: Float,
        val highlightClip: Float,
        val colorCastWarmth: Float,
        val sharpness: Float,
        val histogram: FloatArray
    )

    private fun computeYuvMetrics(
        width: Int,
        height: Int,
        yBuffer: ByteBuffer,
        yRowStride: Int,
        yPixelStride: Int,
        uBuffer: ByteBuffer?,
        uRowStride: Int,
        uPixelStride: Int,
        vBuffer: ByteBuffer?,
        vRowStride: Int,
        vPixelStride: Int
    ): YuvStats {
        val bins = IntArray(32)
        val stepX = (width / 48).coerceAtLeast(2)
        val stepY = (height / 36).coerceAtLeast(2)

        var sumLuma = 0.0
        var shadowCount = 0
        var highlightCount = 0
        var edgeAccum = 0.0
        var count = 0
        var minY = 255
        var maxY = 0
        var prevRowY: Int

        val yCap = yBuffer.capacity()
        var y = 0
        while (y < height) {
            val rowOffset = y * yRowStride
            var prevYVal = -1
            var x = 0
            while (x < width) {
                val idx = rowOffset + x * yPixelStride
                if (idx >= yCap) break
                val luma = yBuffer.get(idx).toInt() and 0xFF
                sumLuma += luma
                if (luma < minY) minY = luma
                if (luma > maxY) maxY = luma
                if (luma <= 28) shadowCount++
                if (luma >= 232) highlightCount++
                bins[(luma shr 3).coerceIn(0, 31)]++

                if (prevYVal >= 0) {
                    edgeAccum += abs(luma - prevYVal)
                }
                if (y > 0) {
                    val upIdx = (y - stepY) * yRowStride + x * yPixelStride
                    if (upIdx in 0 until yCap) {
                        prevRowY = yBuffer.get(upIdx).toInt() and 0xFF
                        edgeAccum += abs(luma - prevRowY)
                    }
                }
                prevYVal = luma
                count++
                x += stepX
            }
            y += stepY
        }

        // Estimate warmth cast from U/V chroma plane averages (V > U means warmer/redder)
        var warmthCast = 0f
        if (uBuffer != null && vBuffer != null) {
            var uSum = 0.0
            var vSum = 0.0
            var cCount = 0
            val cw = width / 2
            val ch = height / 2
            val cStepX = (cw / 16).coerceAtLeast(2)
            val cStepY = (ch / 12).coerceAtLeast(2)
            val uCap = uBuffer.capacity()
            val vCap = vBuffer.capacity()
            var cy = 0
            while (cy < ch) {
                var cx = 0
                while (cx < cw) {
                    val uIdx = cy * uRowStride + cx * uPixelStride
                    val vIdx = cy * vRowStride + cx * vPixelStride
                    if (uIdx < uCap && vIdx < vCap) {
                        uSum += (uBuffer.get(uIdx).toInt() and 0xFF) - 128
                        vSum += (vBuffer.get(vIdx).toInt() and 0xFF) - 128
                        cCount++
                    }
                    cx += cStepX
                }
                cy += cStepY
            }
            if (cCount > 0) {
                val uAvg = (uSum / cCount).toFloat()
                val vAvg = (vSum / cCount).toFloat()
                warmthCast = ((vAvg - uAvg) / 60f).coerceIn(-1f, 1f)
            }
        }

        val safeCount = count.coerceAtLeast(1)
        val maxBin = bins.maxOrNull()?.coerceAtLeast(1) ?: 1
        val normalizedHist = FloatArray(32) { i -> bins[i].toFloat() / maxBin.toFloat() }
        val avgEdge = (edgeAccum / (safeCount * 2.0)).toFloat()

        return YuvStats(
            avgLuma = (sumLuma / (safeCount * 255.0)).toFloat().coerceIn(0f, 1f),
            dynamicRange = ((maxY - minY) / 255f).coerceIn(0f, 1f),
            shadowClip = (shadowCount.toFloat() / safeCount).coerceIn(0f, 1f),
            highlightClip = (highlightCount.toFloat() / safeCount).coerceIn(0f, 1f),
            colorCastWarmth = warmthCast,
            sharpness = (avgEdge / 38f).coerceIn(0f, 1f),
            histogram = normalizedHist
        )
    }
}
