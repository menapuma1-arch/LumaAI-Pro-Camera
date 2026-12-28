package com.lumaai.camera.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.lumaai.camera.data.CapturedMediaItem
import com.lumaai.camera.data.ImageOutputFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaStorageHelper {

    private val timeFormat = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)

    fun rotateAndMirrorBitmap(
        bitmap: Bitmap,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean
    ): Bitmap {
        if (rotationDegrees == 0 && !mirrorHorizontal) return bitmap
        val matrix = Matrix().apply {
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
            if (mirrorHorizontal) postScale(-1f, 1f)
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }

    suspend fun saveBitmapToGallery(
        context: Context,
        bitmap: Bitmap,
        format: ImageOutputFormat,
        appliedSummaryAr: String,
        suffix: String = "AI"
    ): CapturedMediaItem? = withContext(Dispatchers.IO) {
        val timestamp = timeFormat.format(Date())
        val displayName = "LUMA_${timestamp}_${suffix}.${format.extension}"

        val resolver = context.contentResolver
        val contentValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
            put(MediaStore.Images.Media.WIDTH, bitmap.width)
            put(MediaStore.Images.Media.HEIGHT, bitmap.height)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LumaAI Pro")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri: Uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            ?: return@withContext null

        try {
            val compressFormat = when (format) {
                ImageOutputFormat.JPEG_MAX, ImageOutputFormat.JPEG_HIGH -> Bitmap.CompressFormat.JPEG
                ImageOutputFormat.PNG_LOSSLESS -> Bitmap.CompressFormat.PNG
                ImageOutputFormat.WEBP_HIGH -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        @Suppress("DEPRECATION")
                        Bitmap.CompressFormat.WEBP
                    }
                }
            }
            val quality = when (format) {
                ImageOutputFormat.JPEG_MAX -> 100
                ImageOutputFormat.JPEG_HIGH -> 92
                ImageOutputFormat.PNG_LOSSLESS -> 100
                ImageOutputFormat.WEBP_HIGH -> 95
            }

            // Write via temp file when JPEG so we can stamp clean EXIF tags safely
            val fileSize: Long = if (format == ImageOutputFormat.JPEG_MAX || format == ImageOutputFormat.JPEG_HIGH) {
                val tempFile = File.createTempFile("luma_exif_", ".jpg", context.cacheDir)
                try {
                    FileOutputStream(tempFile).use { fos ->
                        bitmap.compress(compressFormat, quality, fos)
                        fos.flush()
                    }
                    runCatching {
                        ExifInterface(tempFile.absolutePath).apply {
                            setAttribute(ExifInterface.TAG_SOFTWARE, "LumaAI Pro Camera v1.0")
                            setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, appliedSummaryAr)
                            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                            saveAttributes()
                        }
                    }
                    resolver.openOutputStream(uri)?.use { out ->
                        tempFile.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    tempFile.length()
                } finally {
                    tempFile.delete()
                }
            } else {
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(compressFormat, quality, out)
                    out.flush()
                }
                queryFileSize(context, uri)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            }

            CapturedMediaItem(
                uri = uri,
                isVideo = false,
                width = bitmap.width,
                height = bitmap.height,
                fileSizeBytes = fileSize,
                appliedSummaryAr = appliedSummaryAr
            )
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }

    fun queryFileSize(context: Context, uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    suspend fun loadRecentLumaPhotos(context: Context, limit: Int = 30): List<CapturedMediaItem> =
        withContext(Dispatchers.IO) {
            val items = mutableListOf<CapturedMediaItem>()
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.WIDTH,
                MediaStore.Images.Media.HEIGHT,
                MediaStore.Images.Media.SIZE,
                MediaStore.Images.Media.DATE_ADDED
            )
            val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
            } else null
            val selectionArgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                arrayOf("%LumaAI Pro%")
            } else null
            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

            runCatching {
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val wCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                    val hCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                    val sCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                    val dCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)

                    var count = 0
                    while (cursor.moveToNext() && count < limit) {
                        val id = cursor.getLong(idCol)
                        val contentUri = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toString())
                        items += CapturedMediaItem(
                            uri = contentUri,
                            isVideo = false,
                            width = cursor.getInt(wCol),
                            height = cursor.getInt(hCol),
                            fileSizeBytes = cursor.getLong(sCol),
                            timestampMs = cursor.getLong(dCol) * 1000L
                        )
                        count++
                    }
                }
            }
            items
        }

    fun deleteMedia(context: Context, uri: Uri): Boolean {
        return runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
    }
}
