package com.example.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.DateTimeUtil
import com.example.data.backup.BackupService
import com.example.data.backup.CsvImportPreview
import com.example.data.backup.CsvTemplateType
import com.example.data.backup.ImportConflictMode
import com.example.data.backup.JsonImportPreview
import com.example.data.backup.SnapshotFileInfo
import com.example.ui.viewmodel.LedgerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportExportScreen(
    viewModel: LedgerViewModel,
    onSuppressNextLock: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by viewModel.prefsState.collectAsStateWithLifecycle()

    var pendingJsonPreview by remember { mutableStateOf<JsonImportPreview?>(null) }
    var pendingZipUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingCsvPreview by remember { mutableStateOf<CsvImportPreview?>(null) }
    var selectedCsvTemplate by remember { mutableStateOf<CsvTemplateType?>(null) }
    var snapshots by remember { mutableStateOf<List<SnapshotFileInfo>>(emptyList()) }

    var webdavUrl by remember(prefs.webdavUrl) { mutableStateOf(prefs.webdavUrl) }
    var webdavUser by remember(prefs.webdavUsername) { mutableStateOf(prefs.webdavUsername) }
    var webdavPass by remember(prefs.webdavPassword) { mutableStateOf(prefs.webdavPassword) }
    var webdavBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        snapshots = viewModel.listLocalSnapshots()
    }

    val saveZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val count = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        viewModel.exportZipToStream(out)
                    } ?: 0
                }
                Toast.makeText(context, "ZIP 图文备份已保存（含 $count 张凭证图）", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val openZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        viewModel.previewZipImport(input)
                    } ?: Result.failure(IllegalArgumentException("无法读取 ZIP 文件"))
                }
                res.onSuccess {
                    pendingZipUri = uri
                    pendingJsonPreview = it
                }.onFailure {
                    Toast.makeText(context, it.message ?: "ZIP 解析失败", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = withContext(Dispatchers.IO) { viewModel.exportJsonString() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                }
                Toast.makeText(context, "JSON 全量备份已保存", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val openJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
                }.orEmpty()
                val res = viewModel.previewJsonImport(raw)
                res.onSuccess { pendingJsonPreview = it }
                    .onFailure { Toast.makeText(context, it.message ?: "JSON 解析失败", Toast.LENGTH_LONG).show() }
            }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val csv = withContext(Dispatchers.IO) { viewModel.exportCsvString() }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                    }
                }
                Toast.makeText(context, "CSV 账单明细已导出 (UTF-8 BOM)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val openCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes != null) BackupService.decodeCsvBytes(bytes) else ""
                }
                pendingCsvPreview = viewModel.previewCsvImport(raw, selectedCsvTemplate)
            }
        }
    }

    fun shareExportFile(filename: String, mime: String, content: String) {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                File(dir, filename).apply { writeText(content, Charsets.UTF_8) }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onSuppressNextLock()
            context.startActivity(Intent.createChooser(intent, "分享备份文件"))
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("导入导出与数据备份") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ZIP Full Backup (JSON + Receipt/Screenshot Images)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("ZIP 图文全量备份（推荐换机）", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "打包 ledger.json 与全部截图/小票凭证图片为一个文件，换手机恢复后图文齐全；仍完全兼容旧版 JSON/CSV。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    onSuppressNextLock()
                                    val name = "qinghe_full_backup_${DateTimeUtil.formatBackupTimestamp()}.zip"
                                    saveZipLauncher.launch(name)
                                },
                                modifier = Modifier.weight(1f).testTag("export_zip_button"),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("导出 ZIP")
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val file = withContext(Dispatchers.IO) {
                                            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                            File(dir, "qinghe_full_backup_${DateTimeUtil.formatBackupTimestamp()}.zip").also { f ->
                                                f.outputStream().use { out -> viewModel.exportZipToStream(out) }
                                            }
                                        }
                                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/zip"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        onSuppressNextLock()
                                        context.startActivity(Intent.createChooser(intent, "分享 ZIP 图文备份"))
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "分享 ZIP")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onSuppressNextLock()
                                openZipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            },
                            modifier = Modifier.fillMaxWidth().testTag("import_zip_button"),
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("从 ZIP 图文备份包恢复")
                        }
                    }
                }
            }

            // JSON Full Backup
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("JSON 全量备份与恢复", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "包含 schema_version、protocol_version、device_id、全部账户/分类/账单/预算/周期账单及软删除记录，可用于换机完整恢复。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    onSuppressNextLock()
                                    val name = "ledger_backup_${DateTimeUtil.formatBackupTimestamp()}.json"
                                    saveJsonLauncher.launch(name)
                                },
                                modifier = Modifier.weight(1f).testTag("export_json_button"),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("导出 JSON")
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val json = withContext(Dispatchers.IO) { viewModel.exportJsonString() }
                                        shareExportFile(
                                            "ledger_backup_${DateTimeUtil.formatBackupTimestamp()}.json",
                                            "application/json",
                                            json,
                                        )
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "分享 JSON")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onSuppressNextLock()
                                openJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            modifier = Modifier.fillMaxWidth().testTag("import_json_button"),
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("从 JSON 备份文件恢复")
                        }
                    }
                }
            }

            // CSV Import / Export
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("CSV 明细导出与模板导入", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "导出采用 UTF-8 with BOM 编码，Excel 打开中文无乱码；导入支持青禾标准 CSV、微信账单 CSV、支付宝账单 CSV。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    onSuppressNextLock()
                                    val name = "ledger_transactions_${DateTimeUtil.formatBackupTimestamp()}.csv"
                                    saveCsvLauncher.launch(name)
                                },
                                modifier = Modifier.weight(1f).testTag("export_csv_button"),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("导出 CSV")
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val csv = withContext(Dispatchers.IO) { viewModel.exportCsvString() }
                                        shareExportFile(
                                            "ledger_transactions_${DateTimeUtil.formatBackupTimestamp()}.csv",
                                            "text/csv",
                                            csv,
                                        )
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "分享 CSV")
                            }
                        }

                        Text("导入模板选择（默认自动识别）", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = selectedCsvTemplate == null,
                                onClick = { selectedCsvTemplate = null },
                                label = { Text("自动") },
                            )
                            CsvTemplateType.entries.forEach { tpl ->
                                FilterChip(
                                    selected = selectedCsvTemplate == tpl,
                                    onClick = { selectedCsvTemplate = tpl },
                                    label = { Text(tpl.name) },
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onSuppressNextLock()
                                openCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                            },
                            modifier = Modifier.fillMaxWidth().testTag("import_csv_button"),
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("选择 CSV 文件预览并导入（支持 GBK / UTF-8）")
                        }
                    }
                }
            }

            // Local Rolling Snapshots (Last 7 days)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("本地防丢滚动快照", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "每日自动留存本机私有快照，最多保留最近 7 份，误操作可一键回滚。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        viewModel.createLocalSnapshot()
                                        snapshots = viewModel.listLocalSnapshots()
                                        Toast.makeText(context, "已生成本地快照", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.testTag("create_snapshot_button"),
                            ) {
                                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("立即快照")
                            }
                        }

                        if (snapshots.isEmpty()) {
                            Text(
                                "暂无自动快照记录，记账后将每日自动生成或点击右上角立即创建。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            snapshots.forEachIndexed { idx, snap ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            scope.launch {
                                                val raw = viewModel.readLocalSnapshot(snap.filePath)
                                                viewModel.previewJsonImport(raw)
                                                    .onSuccess { pendingJsonPreview = it }
                                                    .onFailure { Toast.makeText(context, "快照读取失败", Toast.LENGTH_SHORT).show() }
                                            }
                                        }
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(snap.fileName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${DateTimeUtil.formatLocalDateTime(DateTimeUtil.formatUtcIso(snap.modifiedAtMillis))} · ${(snap.sizeBytes / 1024).coerceAtLeast(1)} KB",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text("恢复", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                }
                                if (idx < snapshots.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                                }
                            }
                        }
                    }
                }
            }

            // Optional WebDAV Cloud Backup
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("WebDAV 云盘私有备份（可选）", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "支持坚果云、Nextcloud、NAS 等标准 WebDAV 目录，仅在您手动点击上传或下载时联网；公网地址强制 HTTPS（局域网/NAS 支持 HTTP）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = webdavUrl,
                            onValueChange = { webdavUrl = it },
                            label = { Text("WebDAV 目录或文件 URL") },
                            placeholder = { Text("https://dav.jianguoyun.com/dav/青禾记账/") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = webdavUser,
                            onValueChange = { webdavUser = it },
                            label = { Text("用户名 / 邮箱") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = webdavPass,
                            onValueChange = { webdavPass = it },
                            label = { Text("应用专用密码") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                enabled = !webdavBusy && webdavUrl.isNotBlank(),
                                onClick = {
                                    viewModel.saveWebdavConfig(webdavUrl, webdavUser, webdavPass)
                                    scope.launch {
                                        webdavBusy = true
                                        val res = viewModel.uploadBackupToWebdav(webdavUrl, webdavUser, webdavPass)
                                        webdavBusy = false
                                        res.onSuccess {
                                            Toast.makeText(context, "已上传至 WebDAV 云盘", Toast.LENGTH_SHORT).show()
                                        }.onFailure {
                                            Toast.makeText(context, it.message ?: "WebDAV 上传失败", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (webdavBusy) "同步中..." else "上传备份")
                            }
                            OutlinedButton(
                                enabled = !webdavBusy && webdavUrl.isNotBlank(),
                                onClick = {
                                    viewModel.saveWebdavConfig(webdavUrl, webdavUser, webdavPass)
                                    scope.launch {
                                        webdavBusy = true
                                        val res = viewModel.downloadBackupFromWebdav(webdavUrl, webdavUser, webdavPass)
                                        webdavBusy = false
                                        res.onSuccess { pendingJsonPreview = it }
                                            .onFailure { Toast.makeText(context, it.message ?: "WebDAV 下载失败", Toast.LENGTH_LONG).show() }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("云端恢复")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingJsonPreview?.let { preview ->
        val isZip = pendingZipUri != null
        AlertDialog(
            onDismissRequest = {
                pendingJsonPreview = null
                pendingZipUri = null
            },
            title = { Text(if (isZip) "确认 ZIP 图文恢复" else "确认 JSON 恢复") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Schema 版本：v${preview.schemaVersion} · 协议 v${preview.protocolVersion}")
                    Text("导出时间：${DateTimeUtil.formatLocalDateTime(preview.exportedAt)}")
                    Text("包含：${preview.accountCount} 账户、${preview.categoryCount} 分类、${preview.transactionCount} 笔交易、${preview.budgetCount} 条预算、${preview.recurringCount} 条周期账单" +
                        if (isZip) "、${preview.attachmentFileCount} 张凭证图" else "")
                    Spacer(Modifier.height(6.dp))
                    Text("请选择冲突恢复策略：", style = MaterialTheme.typography.labelLarge)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val zUri = pendingZipUri
                            if (zUri != null) {
                                val imgCount = withContext(Dispatchers.IO) {
                                    context.contentResolver.openInputStream(zUri)?.use { input ->
                                        viewModel.applyZipImport(input, ImportConflictMode.MERGE)
                                    } ?: 0
                                }
                                Toast.makeText(context, "已合并恢复（含 $imgCount 张凭证图）", Toast.LENGTH_SHORT).show()
                            } else {
                                viewModel.applyJsonImport(preview, ImportConflictMode.MERGE)
                                Toast.makeText(context, "已按更新时间合并恢复", Toast.LENGTH_SHORT).show()
                            }
                            pendingJsonPreview = null
                            pendingZipUri = null
                        }
                    },
                ) { Text("智能合并") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            scope.launch {
                                val zUri = pendingZipUri
                                if (zUri != null) {
                                    val imgCount = withContext(Dispatchers.IO) {
                                        context.contentResolver.openInputStream(zUri)?.use { input ->
                                            viewModel.applyZipImport(input, ImportConflictMode.OVERWRITE)
                                        } ?: 0
                                    }
                                    Toast.makeText(context, "已全量覆盖恢复（含 $imgCount 张凭证图）", Toast.LENGTH_SHORT).show()
                                } else {
                                    viewModel.applyJsonImport(preview, ImportConflictMode.OVERWRITE)
                                    Toast.makeText(context, "已全量覆盖恢复", Toast.LENGTH_SHORT).show()
                                }
                                pendingJsonPreview = null
                                pendingZipUri = null
                            }
                        },
                    ) { Text("全量覆盖", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = {
                        pendingJsonPreview = null
                        pendingZipUri = null
                    }) { Text("取消") }
                }
            },
        )
    }

    pendingCsvPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { pendingCsvPreview = null },
            title = { Text("CSV 导入预览 (${preview.template.label})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "有效流水：${preview.validRows.size} 笔 · 跳过非收支/关闭订单：${preview.skippedCount} 行 · 异常：${preview.errors.size} 行",
                    )
                    Text(
                        "系统将自动匹配微信/支付宝常见分类，并跳过时间与金额重复的已有账单。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (preview.errors.isNotEmpty()) {
                        Text("异常行摘要（前3条）：", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        preview.errors.take(3).forEach { err ->
                            Text("第${err.rowNumber}行：${err.reason}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = preview.validRows.isNotEmpty(),
                    onClick = {
                        scope.launch {
                            val res = viewModel.applyCsvImportWithStats(preview)
                            pendingCsvPreview = null
                            val msg = if (res.skippedDuplicateCount > 0) {
                                "成功导入 ${res.importedCount} 笔，自动去重跳过 ${res.skippedDuplicateCount} 笔"
                            } else {
                                "成功导入 ${res.importedCount} 笔账单"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                ) { Text("确认导入 (${preview.validRows.size})") }
            },
            dismissButton = {
                TextButton(onClick = { pendingCsvPreview = null }) { Text("取消") }
            },
        )
    }
}
