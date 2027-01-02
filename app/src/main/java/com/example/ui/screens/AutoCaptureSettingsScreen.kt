package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.autocapture.LedgerNotificationListenerService
import com.example.autocapture.OfflineOcrService
import com.example.autocapture.ParseOutcome
import com.example.autocapture.ParsingRuleSet
import com.example.core.MoneyUtil
import com.example.data.db.TxType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoCaptureSettingsScreen(
    notificationCaptureEnabled: Boolean,
    smsCaptureEnabled: Boolean,
    ocrMode: String = OfflineOcrService.MODE_OFFLINE_MLKIT,
    ruleSet: ParsingRuleSet,
    currencySymbol: String,
    onToggleNotificationCapture: (Boolean) -> Unit,
    onToggleSmsCapture: (Boolean) -> Unit,
    onSelectOcrMode: (String) -> Unit = {},
    onToggleRule: (String, Boolean) -> Unit,
    onTestParse: (String) -> ParseOutcome,
    onOpenRulesManagement: () -> Unit = {},
    onSuppressNextLock: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var listenerGranted by remember {
        mutableStateOf(LedgerNotificationListenerService.isEnabled(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerGranted = LedgerNotificationListenerService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val smsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onToggleSmsCapture(true)
        } else {
            onToggleSmsCapture(false)
            Toast.makeText(context, "未授权短信权限，已降级为通知监听/手动记账", Toast.LENGTH_LONG).show()
        }
    }

    var testSample by remember { mutableStateOf("微信支付：向喜茶付款29.00元") }
    var testResultText by remember { mutableStateOf<String?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("自动记账设置与规则") },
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
            // Notification Listener Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("支付通知监听（主通道）", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (listenerGranted) "系统权限已授权 · 本地解析，绝不上传原文" else "需前往系统设置开启“通知使用权”",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (listenerGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                )
                            }
                            Switch(
                                checked = notificationCaptureEnabled,
                                onCheckedChange = { onToggleNotificationCapture(it) },
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onSuppressNextLock()
                                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (listenerGranted) "管理通知使用权" else "前往系统设置开启通知监听")
                        }
                    }
                }
            }

            // Optional SMS Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("银行短信解析（可选高级功能）", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "默认关闭。仅在本地匹配消费/入账短信（自动过滤验证码），拒绝权限不影响手动记账。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = smsCaptureEnabled,
                            onCheckedChange = { wantEnable ->
                                if (!wantEnable) {
                                    onToggleSmsCapture(false)
                                } else {
                                    val hasReceive = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECEIVE_SMS,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasReceive) {
                                        onToggleSmsCapture(true)
                                    } else {
                                        onSuppressNextLock()
                                        smsPermLauncher.launch(Manifest.permission.RECEIVE_SMS)
                                    }
                                }
                            },
                        )
                    }
                }
            }

            // Optional OCR Model Selector Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("截图/拍照 OCR 识别模式（可选）", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "支持从微信/支付宝等应用直接「分享截图」到青禾记账，原图会自动保存为凭证附件。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = ocrMode == OfflineOcrService.MODE_OFFLINE_MLKIT,
                                onClick = { onSelectOcrMode(OfflineOcrService.MODE_OFFLINE_MLKIT) },
                                label = { Text("内置离线中文") },
                            )
                            FilterChip(
                                selected = ocrMode == OfflineOcrService.MODE_MANUAL_ONLY,
                                onClick = { onSelectOcrMode(OfflineOcrService.MODE_MANUAL_ONLY) },
                                label = { Text("仅存图不识别") },
                            )
                        }
                        Text(
                            text = if (ocrMode == OfflineOcrService.MODE_OFFLINE_MLKIT) {
                                "当前：使用 ML Kit 离线中文模型，100% 本地识别金额与商户，不上传图片、不依赖 Google 服务。"
                            } else {
                                "当前：关闭 App 内自动 OCR，截图直接存为凭证；可搭配手机自带识屏/提取文字功能分享解析。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // System Quick Entry Guide Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("无需打开 App 的极速记账入口", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "• 桌面小组件：长按手机桌面添加「青禾记账」，支持直接点「+ 极速记支出」或 1 键套用常用模板。\n" +
                                "• 下拉快捷开关：在系统通知栏编辑快捷开关，添加「青禾快记」磁贴，随时随地弹出半屏悬浮键盘。\n" +
                                "• 长按应用图标：直接弹出「快记一笔支出 / 记一笔收入 / 转账还款 / 候选账单」直达菜单。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Share-to-log Tip + Rule Test Simulator
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("规则解析测试台", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "也可在其他 App 中选中账单文本 → 点击系统「分享」→ 选择「青禾记账」直接生成候选账单。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = testSample,
                            onValueChange = { testSample = it },
                            label = { Text("输入测试通知或短信文本") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                val res = onTestParse(testSample)
                                testResultText = when (res) {
                                    is ParseOutcome.Parsed ->
                                        "匹配规则：${res.ruleName}\n类型：${if (res.txType == TxType.INCOME) "收入" else "支出"} · 金额：${MoneyUtil.formatCents(res.amountCents, currencySymbol)}\n商户：${res.merchant ?: "未提取"} · 账户提示：${res.accountHint ?: "默认"}"
                                    is ParseOutcome.Failed -> "解析失败：${res.reason}"
                                    is ParseOutcome.Irrelevant -> "已忽略（非账单或含验证码）"
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("测试解析结果")
                        }
                        if (testResultText != null) {
                            Text(
                                text = testResultText!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // Configurable Rules List
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenRulesManagement,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_rules_management_btn"),
                    ) {
                        Text("管理商户记忆与自定义正则规则")
                    }
                    Text(
                        "内置及自定义解析规则 (JSON 跨端契约 v${ruleSet.version})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(ruleSet.rules, key = { it.id }) { rule ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "关键词：${rule.keywordHints.take(4).joinToString("、")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onToggleRule(rule.id, it) },
                        )
                    }
                }
            }
        }
    }
}
