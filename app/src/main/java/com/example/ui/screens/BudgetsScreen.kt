package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.NotificationHelper
import com.example.data.db.CategoryEntity
import com.example.data.db.TxType
import com.example.data.repo.BudgetStatus
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsScreen(
    monthPeriod: String,
    budgets: List<BudgetStatus>,
    categories: List<CategoryEntity>,
    currencySymbol: String,
    billingCycleStartDay: Int = 1,
    alertsEnabled: Boolean,
    onToggleAlerts: (Boolean) -> Unit,
    onShiftMonth: (Int) -> Unit,
    onSaveBudget: (String, String?, Long) -> Unit,
    onDeleteBudget: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val ledgerColors = LocalLedgerColors.current
    var showAddDialog by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onToggleAlerts(granted)
    }

    val expenseParentCategories = remember(categories) {
        categories.filter { it.type == TxType.EXPENSE && it.parentId == null }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("预算管理") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.testTag("add_budget_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "设置预算")
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { onShiftMonth(-1) }) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上个月")
                            }
                            Text(DateTimeUtil.formatCycleLabel(monthPeriod, billingCycleStartDay), style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { onShiftMonth(1) }) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "下个月")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("超支本地提醒 (80% / 100%)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "预算仅统计支出，不含转账",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = alertsEnabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !NotificationHelper.hasNotificationPermission(context)
                                    ) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        onToggleAlerts(wantEnable)
                                    }
                                },
                            )
                        }
                    }
                }
            }

            if (budgets.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        title = "本月暂无预算计划",
                        subtitle = "点击右下角「+」设置月度总预算或餐饮、购物等分类预算，超支 80%/100% 自动提醒。",
                        actionLabel = "设置月度预算",
                        onAction = { showAddDialog = true },
                    )
                }
            } else {
                items(budgets, key = { it.budget.id }) { bs ->
                    val pct = (bs.ratio * 100).toInt()
                    val statusColor = when {
                        bs.ratio >= 1f -> ledgerColors.expense
                        bs.ratio >= 0.8f -> ledgerColors.warning
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = bs.category?.name ?: "月度总预算",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = if (bs.remaining >= 0) {
                                            "剩余 ${MoneyUtil.formatCents(bs.remaining, currencySymbol)}"
                                        } else {
                                            "已超支 ${MoneyUtil.formatCents(-bs.remaining, currencySymbol)}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = statusColor,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${pct}%",
                                        style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                                        color = statusColor,
                                    )
                                    IconButton(onClick = { onDeleteBudget(bs.budget.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除预算", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { bs.ratio.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                                color = statusColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "已用 ${MoneyUtil.formatCents(bs.spent, currencySymbol)} / 预算 ${MoneyUtil.formatCents(bs.budget.amount, currencySymbol)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var selectedCatId by remember { mutableStateOf<String?>(null) }
        var amountText by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("设置 ${DateTimeUtil.formatCycleLabel(monthPeriod, billingCycleStartDay)} 预算") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("预算范围", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedCatId == null,
                            onClick = { selectedCatId = null },
                            label = { Text("月度总预算") },
                        )
                        expenseParentCategories.forEach { cat ->
                            FilterChip(
                                selected = selectedCatId == cat.id,
                                onClick = { selectedCatId = cat.id },
                                label = { Text(cat.name) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("预算金额 ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("budget_amount_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = MoneyUtil.yuanStringToCents(amountText)
                        if (cents != null && cents > 0) {
                            onSaveBudget(monthPeriod, selectedCatId, cents)
                            showAddDialog = false
                        }
                    },
                    modifier = Modifier.testTag("budget_save_button"),
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("取消") }
            },
        )
    }
}
