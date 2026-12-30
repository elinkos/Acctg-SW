package com.example.data.backup

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SnapshotFileInfo(
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val modifiedAtMillis: Long,
)

class SnapshotAndWebDavService(private val context: Context) {

    private fun snapshotDir(): File = File(context.filesDir, "auto_snapshots").apply {
        if (!exists()) mkdirs()
    }

    suspend fun writeLocalSnapshot(
        jsonContent: String,
        timestamped: Boolean = false,
        maxToKeep: Int = 7,
    ): SnapshotFileInfo = withContext(Dispatchers.IO) {
        val dir = snapshotDir()
        val stamp = if (timestamped) {
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        } else {
            SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        }
        val file = File(dir, "snapshot_${stamp}.json")
        file.writeText(jsonContent, Charsets.UTF_8)

        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
        if (files.size > maxToKeep) {
            files.drop(maxToKeep).forEach { runCatching { it.delete() } }
        }

        SnapshotFileInfo(
            fileName = file.name,
            filePath = file.absolutePath,
            sizeBytes = file.length(),
            modifiedAtMillis = file.lastModified(),
        )
    }

    suspend fun listLocalSnapshots(): List<SnapshotFileInfo> = withContext(Dispatchers.IO) {
        val dir = snapshotDir()
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?.map {
                SnapshotFileInfo(
                    fileName = it.name,
                    filePath = it.absolutePath,
                    sizeBytes = it.length(),
                    modifiedAtMillis = it.lastModified(),
                )
            }
            ?: emptyList()
    }

    suspend fun readSnapshot(filePath: String): String = withContext(Dispatchers.IO) {
        File(filePath).readText(Charsets.UTF_8)
    }

    fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun normalizeWebDavTargetUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        require(trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            "WebDAV 地址须以 http:// 或 https:// 开头"
        }
        return if (trimmed.endsWith(".json", ignoreCase = true)) {
            trimmed
        } else {
            "${trimmed.trimEnd('/')}/qinghe_ledger_backup.json"
        }
    }

    private fun buildAuthHeader(username: String, password: String): String? {
        if (username.isBlank() && password.isBlank()) return null
        val token = Base64.encodeToString(
            "$username:$password".toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP,
        )
        return "Basic $token"
    }

    suspend fun uploadBackup(
        rawUrl: String,
        username: String,
        password: String,
        jsonContent: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val targetUrl = normalizeWebDavTargetUrl(rawUrl)
            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                buildAuthHeader(username, password)?.let { setRequestProperty("Authorization", it) }
            }
            try {
                conn.outputStream.use { out ->
                    out.write(jsonContent.toByteArray(Charsets.UTF_8))
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val err = runCatching { conn.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                    throw IllegalStateException("WebDAV 上传失败 (HTTP $code) $err".trim())
                }
                targetUrl
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadBackup(
        rawUrl: String,
        username: String,
        password: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val targetUrl = normalizeWebDavTargetUrl(rawUrl)
            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                buildAuthHeader(username, password)?.let { setRequestProperty("Authorization", it) }
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("WebDAV 下载失败 (HTTP $code)")
                }
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }
    }
}
