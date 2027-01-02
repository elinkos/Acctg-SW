package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.data.db.AccountEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.RecurringBillEntity
import com.example.data.db.RecurringRuleType
import com.example.data.db.TxType
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.theme.MoneyBodyTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecurringBillsScreen(
    bills: List<RecurringBillEntity>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    currencySymbol: String,
    onSaveBill: (
        existing: RecurringBillEntity?,
        name: String,
        type: String,
        amountCents: Long,
        accountId: String,
        toAccountId: String?,
        categoryId: String?,
        rule: String,
        intervalDays: Int,
        nextDueAtUtc: String,
        remindDays: Int,
        enabled: Boolean,
    ) -> Unit,
    onToggleEnabled: (RecurringBillEntity, Boolean) -> Unit,
    onConfirmBill: (String, Long?) -> Unit,
    onSkipBill: (String) -> Unit,
    onDeleteBill: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val activeAccounts = remember(accounts) { accounts.filter { !it.archived } }
    val accMap = remember(accounts) { accounts.associateBy { it.id } }
    val catMap = remember(categories) { categories.associateBy { it.id } }

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingBill by remember { mutableStateOf<RecurringBillEntity?>(null) }
    var confirmingBill by remember { mutableStateOf<RecurringBillEntity?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("周期账单") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingBill = null
                    showCreateDialog = true
                },
                modifier = Modifier.testTag("add_recurring_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新增周期账单")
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
            if (bills.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        title = "暂无周期账单",
                        subtitle = "添加房租、会员订阅、信用卡还款等周期账单，到期提醒后一键确认入账（首版不自动扣账，避免误扣）。",
                        actionLabel = "添加周期账单",
                        onAction = { showCreateDialog = true },
                    )
                }
            } else {
                items(bills, key = { it.id }) { bill ->
                    val accName = accMap[bill.accountId]?.name ?: "账户"
                    val catName = bill.categoryId?.let { catMap[it]?.name } ?: "转账"
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bill.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${RecurringRuleType.displayName(bill.rule, bill.intervalDays)} · $catName · $accName",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "下次到期：${DateTimeUtil.formatLocalDate(bill.nextDueAt)}（提前${bill.remindDays}天提醒）",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        MoneyUtil.formatCents(bill.amount, currencySymbol),
                                        style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                                    )
                                    Switch(
                                        checked = bill.enabled,
                                        onCheckedChange = { onToggleEnabled(bill, it) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { confirmingBill = bill },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("确认入账")
                                }
                                OutlinedButton(
                                    onClick = { onSkipBill(bill.id) },
                                ) {
                                    Text("跳过本次")
                                }
                                IconButton(onClick = { onDeleteBill(bill.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmingBill?.let { bill ->
        var amountInput by remember(bill.id) { mutableStateOf(MoneyUtil.centsToPlainYuan(bill.amount)) }
        AlertDialog(
            onDismissRequest = { confirmingBill = null },
            title = { Text("确认周期入账：${bill.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("确认后将生成一条实际账单，并将下次到期日顺延至下一周期。")
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text("本次实际金额 ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = MoneyUtil.yuanStringToCents(amountInput)
                        if (cents != null && cents > 0) {
                            onConfirmBill(bill.id, cents)
                            confirmingBill = null
                        }
                    },
                ) { Text("确认入账") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingBill = null }) { Text("取消") }
            },
        )
    }

    if (showCreateDialog && activeAccounts.isNotEmpty()) {
        RecurringEditorDialog(
            existing = editingBill,
            accounts = activeAccounts,
            categories = categories,
            currencySymbol = currencySymbol,
            onDismiss = { showCreateDialog = false },
            onSave = { name, type, amountCents, accId, toAccId, catId, rule, interval, dueUtc, remind ->
                onSaveBill(editingBill, name, type, amountCents, accId, toAccId, catId, rule, interval, dueUtc, remind, true)
                showCreateDialog = false
            },
        )
    }
}

@Composable
private fun RecurringEditorDialog(
    existing: RecurringBillEntity?,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (String, String, Long, String, String?, String?, String, Int, String, Int) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: TxType.EXPENSE) }
    var amountText by remember { mutableStateOf(existing?.let { MoneyUtil.centsToPlainYuan(it.amount) } ?: "") }
    var accountId by remember { mutableStateOf(existing?.accountId ?: accounts.first().id) }
    var categoryId by remember {
        mutableStateOf(existing?.categoryId ?: categories.firstOrNull { it.type == TxType.EXPENSE && it.parentId == null }?.id)
    }
    var rule by remember { mutableStateOf(existing?.rule ?: RecurringRuleType.MONTHLY) }
    var intervalDaysText by remember { mutableStateOf((existing?.intervalDays ?: 30).toString()) }
    var remindDaysText by remember { mutableStateOf((existing?.remindDays ?: 1).toString()) }

    val rules = listOf(
        RecurringRuleType.DAILY,
        RecurringRuleType.WEEKLY,
        RecurringRuleType.MONTHLY,
        RecurringRuleType.YEARLY,
        RecurringRuleType.CUSTOM_DAYS,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "新建周期账单" else "编辑周期账单") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（如：房租、视频会员）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("recurring_name_input"),
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("金额 ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("recurring_amount_input"),
                )
                Text("周期规则", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rules.forEach { r ->
                        FilterChip(
                            selected = rule == r,
                            onClick = { rule = r },
                            label = { Text(RecurringRuleType.displayName(r)) },
                        )
                    }
                }
                if (rule == RecurringRuleType.CUSTOM_DAYS) {
                    OutlinedTextField(
                        value = intervalDaysText,
                        onValueChange = { intervalDaysText = it },
                        label = { Text("间隔天数") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                }
                Text("扣款/入账账户", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    accounts.forEach { acc ->
                        FilterChip(
                            selected = accountId == acc.id,
                            onClick = { accountId = acc.id },
                            label = { Text(acc.name) },
                        )
                    }
                }
                Text("分类", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categories.filter { it.type == type && it.parentId == null }.forEach { cat ->
                        FilterChip(
                            selected = categoryId == cat.id,
                            onClick = { categoryId = cat.id },
                            label = { Text(cat.name) },
                        )
                    }
                }
                OutlinedTextField(
                    value = remindDaysText,
                    onValueChange = { remindDaysText = it },
                    label = { Text("提前提醒天数") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cents = MoneyUtil.yuanStringToCents(amountText)
                    if (name.isNotBlank() && cents != null && cents > 0) {
                        onSave(
                            name.trim(),
                            type,
                            cents,
                            accountId,
                            null,
                            categoryId,
                            rule,
                            intervalDaysText.toIntOrNull()?.coerceAtLeast(1) ?: 30,
                            existing?.nextDueAt ?: DateTimeUtil.nowUtcIso(),
                            remindDaysText.toIntOrNull()?.coerceAtLeast(0) ?: 1,
                        )
                    }
                },
                modifier = Modifier.testTag("recurring_save_button"),
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
