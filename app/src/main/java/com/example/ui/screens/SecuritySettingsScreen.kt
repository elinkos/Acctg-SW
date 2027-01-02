package com.example.ui.screens

import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.ImageStorageHelper
import com.example.data.db.AccountEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.TxType
import com.example.data.prefs.UserPrefsSnapshot
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySettingsScreen(
    prefs: UserPrefsSnapshot,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    onSetupPinLock: (String, Boolean) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onDisableAppLock: () -> Unit,
    onSelectDefaultAccount: (String) -> Unit,
    onSelectDefaultExpenseCategory: (String) -> Unit,
    onSelectCurrencySymbol: (String) -> Unit,
    onSelectDarkThemeMode: (String) -> Unit,
    onToggleLaunchToAddMode: (Boolean) -> Unit,
    onSelectBillingCycleStartDay: (Int) -> Unit,
    onGetStorageStats: suspend () -> ImageStorageHelper.StorageStats = {
        ImageStorageHelper.StorageStats(0, 0L, 0L)
    },
    onCleanupStorage: suspend () -> Int = { 0 },
    onClearAllData: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val biometricAvailable = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }

    var showPinSetupDialog by remember { mutableStateOf(false) }
    var showCustomCycleDayDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showClearConfirmStep by remember { mutableStateOf(0) } // 0=none, 1=first, 2=second
    var storageStats by remember { mutableStateOf(ImageStorageHelper.StorageStats(0, 0L, 0L)) }

    LaunchedEffect(Unit) {
        storageStats = onGetStorageStats()
    }

    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    val activeAccounts = remember(accounts) { accounts.filter { !it.archived } }
    val expenseCats = remember(categories) { categories.filter { it.type == TxType.EXPENSE && it.parentId == null } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("安全与偏好设置") },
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
            // App Lock
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = cardBorder,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("应用锁与隐私保护", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("启用 6 位数字密码锁", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "冷启动及从后台返回前台时验证",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = prefs.appLockEnabled,
                                onCheckedChange = { enable ->
                                    if (enable) showPinSetupDialog = true
                                    else onDisableAppLock()
                                },
                                modifier = Modifier.testTag("app_lock_switch"),
                            )
                        }
                        if (prefs.appLockEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("生物识别解锁（指纹/面容）", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (biometricAvailable) "设备支持生物识别" else "当前设备未配置生物识别，将使用密码解锁",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = prefs.biometricEnabled && biometricAvailable,
                                    enabled = biometricAvailable,
                                    onCheckedChange = onToggleBiometric,
                                )
                            }
                            OutlinedButton(onClick = { showPinSetupDialog = true }) {
                                Text("修改密码")
                            }
                        }
                    }
                }
            }

            // Defaults & Theme
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = cardBorder,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("记账默认偏好", style = MaterialTheme.typography.titleMedium)

                        Text("默认记账账户", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            activeAccounts.forEach { acc ->
                                FilterChip(
                                    selected = prefs.defaultAccountId == acc.id,
                                    onClick = { onSelectDefaultAccount(acc.id) },
                                    label = { Text(acc.name) },
                                )
                            }
                        }

                        Text("默认支出分类", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            expenseCats.forEach { cat ->
                                FilterChip(
                                    selected = prefs.defaultExpenseCategoryId == cat.id,
                                    onClick = { onSelectDefaultExpenseCategory(cat.id) },
                                    label = { Text(cat.name) },
                                )
                            }
                        }

                        Text("货币符号（首版固定 CNY）", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("¥", "CNY ").forEach { sym ->
                                FilterChip(
                                    selected = prefs.currencySymbol == sym,
                                    onClick = { onSelectCurrencySymbol(sym) },
                                    label = { Text(sym.trim()) },
                                )
                            }
                        }

                        Text("外观主题", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (k, label) ->
                                FilterChip(
                                    selected = prefs.darkThemeMode == k,
                                    onClick = { onSelectDarkThemeMode(k) },
                                    label = { Text(label) },
                                )
                            }
                        }

                        Text(
                            "月度账单起始日（发薪日）：每月 ${prefs.billingCycleStartDay} 日",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(1, 5, 10, 15, 20).forEach { day ->
                                FilterChip(
                                    selected = prefs.billingCycleStartDay == day,
                                    onClick = { onSelectBillingCycleStartDay(day) },
                                    label = { Text("${day}日") },
                                    modifier = Modifier.testTag("cycle_day_$day"),
                                )
                            }
                            FilterChip(
                                selected = prefs.billingCycleStartDay !in listOf(1, 5, 10, 15, 20),
                                onClick = { showCustomCycleDayDialog = true },
                                label = { Text("自定义") },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("打开 App 直接进入「记一笔」", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "适合习惯极速随手记账，省去首页跳转步骤",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = prefs.launchToAddMode,
                                onCheckedChange = onToggleLaunchToAddMode,
                                modifier = Modifier.testTag("launch_to_add_switch"),
                            )
                        }
                    }
                }
            }

            // Storage & Orphaned Cache Cleanup
            item {
                val attMb = String.format(Locale.US, "%.2f", storageStats.attachmentBytes / (1024.0 * 1024.0))
                val camMb = String.format(Locale.US, "%.2f", storageStats.tempCameraBytes / (1024.0 * 1024.0))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = cardBorder,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("存储与缓存管理", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "账单附件：${storageStats.attachmentFileCount} 张（$attMb MB） · 拍照临时缓存：$camMb MB",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val cleaned = onCleanupStorage()
                                    storageStats = onGetStorageStats()
                                    val msg = if (cleaned > 0) "已清理 $cleaned 个孤立/临时文件" else "存储空间已很整洁，无需清理"
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cleanup_storage_btn"),
                        ) {
                            Text("清理孤立图片与临时缓存")
                        }
                    }
                }
            }

            // Privacy & Danger Zone
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = cardBorder,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("隐私政策与数据安全", style = MaterialTheme.typography.titleMedium)
                        Text("版本号：V0.3 (Schema v3 / Protocol v1)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(
                            onClick = { showPrivacyDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("查看隐私政策与权限说明")
                        }
                        Button(
                            onClick = { showClearConfirmStep = 1 },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("清空全部本地账本数据")
                        }
                    }
                }
            }
        }
    }

    if (showCustomCycleDayDialog) {
        var dayInput by remember { mutableStateOf(prefs.billingCycleStartDay.toString()) }
        AlertDialog(
            onDismissRequest = { showCustomCycleDayDialog = false },
            title = { Text("自定义月度起始日 (1-28)") },
            text = {
                OutlinedTextField(
                    value = dayInput,
                    onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) dayInput = it },
                    label = { Text("每月几号作为起始日（如发薪日 12）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val d = dayInput.toIntOrNull()?.coerceIn(1, 28)
                        if (d != null) {
                            onSelectBillingCycleStartDay(d)
                            showCustomCycleDayDialog = false
                        }
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomCycleDayDialog = false }) { Text("取消") }
            },
        )
    }

    if (showPinSetupDialog) {
        var pin1 by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinSetupDialog = false },
            title = { Text("设置 6 位数字应用锁密码") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pin1,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin1 = it },
                        label = { Text("输入 6 位数字密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = pin2,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin2 = it },
                        label = { Text("再次确认密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (pin1.length == 6 && pin1 == pin2) {
                            onSetupPinLock(pin1, biometricAvailable)
                            showPinSetupDialog = false
                            Toast.makeText(context, "应用锁已启用", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "请输入两次一致的 6 位数字密码", Toast.LENGTH_SHORT).show()
                        }
                    },
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showPinSetupDialog = false }) { Text("取消") }
            },
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("青禾记账隐私政策与权限说明") },
            text = {
                Text(
                    """
                    1. 本地优先存储：您的所有记账、账户、预算与附件图片均保存在本机私有存储空间中。默认不联网、不上传任何账单原文；仅在您主动配置并点击 WebDAV 备份时连接您的指定服务器。
                    2. 通知使用权（可选）：仅用于在本地识别微信、支付宝及银行消费通知并生成“候选账单”，验证码等非账单消息自动忽略，不上传服务器。
                    3. 短信权限（可选高级功能）：默认关闭，仅在您主动开启后于本地解析银行消费短信。
                    4. 相机与相册：相册使用系统零权限照片选择器；相机权限仅在拍照上传账单凭证时申请。
                    5. 本地通知与生物识别：分别用于预算超支/周期到期提醒与应用锁解锁。
                    """.trimIndent(),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text("我已知晓") }
            },
        )
    }

    if (showClearConfirmStep == 1) {
        AlertDialog(
            onDismissRequest = { showClearConfirmStep = 0 },
            title = { Text("确认清空全部数据？") },
            text = { Text("此操作将永久删除本机所有账单、账户、预算与规则，建议先导出 JSON 备份。") },
            confirmButton = {
                TextButton(onClick = { showClearConfirmStep = 2 }) {
                    Text("继续清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmStep = 0 }) { Text("取消") }
            },
        )
    } else if (showClearConfirmStep == 2) {
        AlertDialog(
            onDismissRequest = { showClearConfirmStep = 0 },
            title = { Text("二次确认：不可撤销") },
            text = { Text("清空后将重置为初始默认账户与分类，确定立即执行吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmStep = 0
                        onClearAllData()
                        Toast.makeText(context, "本地数据已清空并重置", Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text("确认永久清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmStep = 0 }) { Text("取消") }
            },
        )
    }
}
