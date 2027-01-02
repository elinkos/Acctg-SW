package com.example.autocapture

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Optional on-device offline Chinese OCR engine backed by bundled ML Kit model.
 * Zero network calls; works on devices without Google Play Services.
 */
object OfflineOcrService {
    const val MODE_OFFLINE_MLKIT = "offline_mlkit"
    const val MODE_MANUAL_ONLY = "manual_only"

    fun modeLabel(mode: String): String = when (mode) {
        MODE_MANUAL_ONLY -> "仅存图不识别（配合手机自带 OCR）"
        else -> "内置中文离线 OCR（ML Kit）"
    }

    suspend fun recognizeText(context: Context, imageUri: Uri): Result<String> {
        return runCatching {
            val image = InputImage.fromFilePath(context, imageUri)
            val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        val cleaned = visionText.text
                            .lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .joinToString("\n")
                        if (cont.isActive) cont.resume(cleaned)
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) cont.resumeWith(Result.failure(e))
                    }
                    .addOnCompleteListener {
                        runCatching { recognizer.close() }
                    }
                cont.invokeOnCancellation {
                    runCatching { recognizer.close() }
                }
            }
        }
    }
}
