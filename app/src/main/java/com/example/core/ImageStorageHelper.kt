package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
            val bitmap = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return null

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
