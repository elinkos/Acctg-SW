package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object ImageStorageHelper {
    data class CompressedImageResult(
        val localPath: String,
        val mime: String,
        val sizeBytes: Long,
    )

    fun createCameraOutputUri(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, "camera_tmp").apply { mkdirs() }
        val file = File(dir, "cam_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return uri to file
    }

    fun compressAndSaveUri(context: Context, sourceUri: Uri): CompressedImageResult? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            val maxDim = 1280
            var sampleSize = 1
            val w = boundsOpts.outWidth
            val h = boundsOpts.outHeight
            if (w > maxDim || h > maxDim) {
                while (w / sampleSize > maxDim * 2 || h / sampleSize > maxDim * 2) {
                    sampleSize *= 2
                }
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return null

            val orientation = runCatching {
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    ExifInterface(input).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val bitmap = transformBitmap(decoded, orientation, maxDim)

            val attachmentsDir = File(context.filesDir, "attachments").apply { mkdirs() }
            val outFile = File(attachmentsDir, "att_${UuidV7.generate()}.jpg")
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            bitmap.recycle()
            CompressedImageResult(
                localPath = outFile.absolutePath,
                mime = "image/jpeg",
                sizeBytes = outFile.length(),
            )
        }.getOrNull()
    }

    private fun transformBitmap(source: Bitmap, orientation: Int, maxDim: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        val longestSide = maxOf(source.width, source.height)
        if (longestSide > maxDim) {
            val scale = maxDim.toFloat() / longestSide.toFloat()
            matrix.postScale(scale, scale)
        }
        if (matrix.isIdentity) return source
        val transformed = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (transformed !== source) {
            source.recycle()
        }
        return transformed
    }

    data class StorageStats(
        val attachmentFileCount: Int,
        val attachmentBytes: Long,
        val tempCameraBytes: Long,
    )

    fun calculateStorageStats(context: Context): StorageStats {
        val attFiles = File(context.filesDir, "attachments").listFiles().orEmpty()
        val camFiles = File(context.cacheDir, "camera_tmp").listFiles().orEmpty()
        return StorageStats(
            attachmentFileCount = attFiles.size,
            attachmentBytes = attFiles.sumOf { it.length() },
            tempCameraBytes = camFiles.sumOf { it.length() },
        )
    }

    fun cleanupOrphanedFiles(context: Context, activePaths: Set<String>): Int {
        var deletedCount = 0
        File(context.filesDir, "attachments").listFiles().orEmpty().forEach { f ->
            if (f.absolutePath !in activePaths && f.delete()) {
                deletedCount++
            }
        }
        File(context.cacheDir, "camera_tmp").listFiles().orEmpty().forEach { f ->
            if (f.delete()) {
                deletedCount++
            }
        }
        return deletedCount
    }
}
