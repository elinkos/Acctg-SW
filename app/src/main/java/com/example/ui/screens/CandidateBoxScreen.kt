package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.data.db.CandidateBillEntity
import com.example.data.db.CandidateStatus
import com.example.data.db.TxSource
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CandidateBoxScreen(
    candidates: List<CandidateBillEntity>,
    currencySymbol: String,
    onPasteAndParse: suspend (String) -> CandidateBillEntity?,
    onQuickConfirmCandidate: (CandidateBillEntity) -> Unit = {},
    onQuickConfirmAll: () -> Unit = {},
    onConfirmCandidateInEditor: (String) -> Unit,
    onIgnoreCandidate: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val ledgerColors = LocalLedgerColors.current
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    var tabIndex by remember { mutableIntStateOf(0) } // 0: 待确认, 1: 解析失败, 2: 抓取日志
    var showPasteDialog by remember { mutableStateOf(false) }

    val pendingList = remember(candidates) { candidates.filter { it.status == CandidateStatus.PENDING } }
    val confirmableCount = remember(pendingList) { pendingList.count { (it.parsedAmount ?: 0L) > 0L } }
    val failedList = remember(candidates) { candidates.filter { it.status == CandidateStatus.FAILED } }
    val displayed = when (tabIndex) {
        0 -> pendingList
        1 -> failedList
        else -> candidates
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("候选账单箱与抓取日志") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showPasteDialog = true },
                modifier = Modifier.testTag("paste_bill_text_fab"),
            ) {
                Icon(Icons.Rounded.ContentPasteGo, contentDescription = "粘贴文本解析")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PrimaryTabRow(selectedTabIndex = tabIndex) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("待确认 (${pendingList.size})") })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("解析失败 (${failedList.size})") })
                Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("抓取日志 (${candidates.size})") })
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (displayed.isEmpty()) {
                    item {
                        EmptyLedgerCard(
                            title = "暂无候选账单记录",
                            subtitle = "开启通知监听后，微信/支付宝/银行消费通知会自动汇总到这里，也可点击右下角粘贴账单文本测试解析。",
                            actionLabel = "粘贴文本解析",
                            onAction = { showPasteDialog = true },
                        )
                    }
                } else {
                    if (tabIndex == 0 && confirmableCount >= 2) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                border = cardBorder,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "$confirmableCount 笔金额已识别，按商户规则入账",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    FilledTonalButton(
                                        onClick = onQuickConfirmAll,
                                        modifier = Modifier.testTag("candidates_confirm_all_btn"),
                                    ) {
                                        Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("全部确认")
                                    }
                                }
                            }
                        }
                    }
                    items(displayed, key = { it.id }) { cand ->
                        val statusColor = when (cand.status) {
                            CandidateStatus.PENDING -> ledgerColors.warning
                            CandidateStatus.CONFIRMED -> ledgerColors.income
                            CandidateStatus.FAILED -> ledgerColors.expense
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            border = cardBorder,
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${TxSource.displayName(cand.source)} · ${CandidateStatus.displayName(cand.status)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = statusColor,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = DateTimeUtil.formatLocalDateTime(cand.parsedTime),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cand.parsedMerchant ?: cand.parsedAccountHint ?: "未识别商户",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        Text(
                                            text = cand.rawText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (cand.failReason != null) {
                                            Text(
                                                text = "原因：${cand.failReason}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ledgerColors.expense,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = cand.parsedAmount?.let { MoneyUtil.formatCents(it, currencySymbol) } ?: "待补录",
                                        style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                                    )
                                }

                                if (cand.status == CandidateStatus.PENDING || cand.status == CandidateStatus.FAILED) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (cand.status == CandidateStatus.PENDING && (cand.parsedAmount ?: 0L) > 0L) {
                                            Button(
                                                onClick = { onQuickConfirmCandidate(cand) },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("candidate_quick_confirm_${cand.id}"),
                                            ) {
                                                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("快速入账")
                                            }
                                            OutlinedButton(
                                                onClick = { onConfirmCandidateInEditor(cand.id) },
                                            ) {
                                                Text("修改")
                                            }
                                        } else {
                                            Button(
                                                onClick = { onConfirmCandidateInEditor(cand.id) },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(if (cand.status == CandidateStatus.FAILED) "手动补录" else "确认 / 修改入账")
                                            }
                                        }
                                        TextButton(
                                            onClick = { onIgnoreCandidate(cand.id) },
                                        ) {
                                            Text("忽略")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPasteDialog) {
        var rawInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("粘贴账单文本解析") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "支持粘贴微信/支付宝通知、银行消费短信或任意支付摘要（例如：微信支付：向星巴克付款38.50元）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = rawInput,
                        onValueChange = { rawInput = it },
                        label = { Text("粘贴支付通知或短信内容") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag("paste_bill_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val txt = rawInput.trim()
                        if (txt.isNotEmpty()) {
                            scope.launch {
                                onPasteAndParse(txt)
                                showPasteDialog = false
                            }
                        }
                    },
                    modifier = Modifier.testTag("paste_bill_confirm"),
                ) { Text("立即解析") }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) { Text("取消") }
            },
        )
    }
}
