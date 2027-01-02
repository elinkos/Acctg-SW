package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import com.example.data.db.AccountType
import com.example.data.db.CategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.repo.AccountWithBalance
import com.example.ui.components.CategoryIconMapper
import com.example.ui.components.TransactionItemRow
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle
import com.example.ui.theme.MoneyTitleTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    accountsWithBalance: List<AccountWithBalance>,
    allTransactions: List<TransactionEntity>,
    categories: List<CategoryEntity>,
    currencySymbol: String,
    onSaveAccount: (AccountEntity?, String, String, Long, Boolean, Int?, Int?) -> Unit,
    onToggleArchive: (String, Boolean) -> Unit,
    onTransactionClick: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val ledgerColors = LocalLedgerColors.current
    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var inspectingAccount by remember { mutableStateOf<AccountWithBalance?>(null) }

    val activeAccounts = remember(accountsWithBalance) { accountsWithBalance.filter { !it.account.archived } }
    val archivedAccounts = remember(accountsWithBalance) { accountsWithBalance.filter { it.account.archived } }
    val totalAssets = remember(activeAccounts) {
        activeAccounts.filter { it.account.includeInAssets && it.currentBalance > 0 }.sumOf { it.currentBalance }
    }
    val totalLiabilities = remember(activeAccounts) {
        activeAccounts.filter { it.account.includeInAssets && it.currentBalance < 0 }
            .sumOf { kotlin.math.abs(it.currentBalance) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("账户管理") },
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
                    editingAccount = null
                    showCreateDialog = true
                },
                modifier = Modifier.testTag("add_account_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新增账户")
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
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("净资产", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(
                                MoneyUtil.formatCents(totalAssets - totalLiabilities, currencySymbol),
                                style = MoneyTitleTextStyle,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("总资产 ${MoneyUtil.formatCents(totalAssets, currencySymbol)}", style = MaterialTheme.typography.bodySmall, color = ledgerColors.income)
                            Text("总负债 ${MoneyUtil.formatCents(totalLiabilities, currencySymbol)}", style = MaterialTheme.typography.bodySmall, color = ledgerColors.expense)
                        }
                    }
                }
            }

            items(activeAccounts, key = { it.account.id }) { ab ->
                AccountCardRow(
                    ab = ab,
                    currencySymbol = currencySymbol,
                    onClick = { inspectingAccount = ab },
                    onEdit = {
                        editingAccount = ab.account
                        showCreateDialog = true
                    },
                    onToggleArchive = { onToggleArchive(ab.account.id, true) },
                )
            }

            if (archivedAccounts.isNotEmpty()) {
                item {
                    Text(
                        "已归档账户（不可新记账，保留历史流水）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(archivedAccounts, key = { it.account.id }) { ab ->
                    AccountCardRow(
                        ab = ab,
                        currencySymbol = currencySymbol,
                        onClick = { inspectingAccount = ab },
                        onEdit = {
                            editingAccount = ab.account
                            showCreateDialog = true
                        },
                        onToggleArchive = { onToggleArchive(ab.account.id, false) },
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        AccountEditorDialog(
            existing = editingAccount,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, type, initCents, include, billingDay, repaymentDay ->
                onSaveAccount(editingAccount, name, type, initCents, include, billingDay, repaymentDay)
                showCreateDialog = false
            },
        )
    }

    inspectingAccount?.let { ab ->
        val catMap = remember(categories) { categories.associateBy { it.id } }
        val accMap = remember(accountsWithBalance) { accountsWithBalance.associate { it.account.id to it.account } }
        val accTxs = remember(allTransactions, ab.account.id) {
            allTransactions.filter { it.accountId == ab.account.id || it.toAccountId == ab.account.id }
        }
        val (accInflow, accOutflow) = remember(accTxs, ab.account.id) {
            var inflow = 0L
            var outflow = 0L
            for (t in accTxs) {
                when (t.type) {
                    com.example.data.db.TxType.INCOME, com.example.data.db.TxType.REFUND -> {
                        if (t.accountId == ab.account.id) inflow += t.amount
                    }
                    com.example.data.db.TxType.EXPENSE -> {
                        if (t.accountId == ab.account.id) outflow += t.amount
                    }
                    com.example.data.db.TxType.TRANSFER -> {
                        if (t.accountId == ab.account.id) outflow += t.amount
                        if (t.toAccountId == ab.account.id) inflow += t.amount
                    }
                }
            }
            inflow to outflow
        }
        ModalBottomSheet(onDismissRequest = { inspectingAccount = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(ab.account.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${AccountType.displayName(ab.account.type)} · 余额 ${MoneyUtil.formatCents(ab.currentBalance, currencySymbol)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        "账户流入(含互转/退款) +${MoneyUtil.formatCents(accInflow, currencySymbol)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ledgerColors.income,
                    )
                    Text(
                        "账户流出(含互转) -${MoneyUtil.formatCents(accOutflow, currencySymbol)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ledgerColors.expense,
                    )
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                if (accTxs.isEmpty()) {
                    Text(
                        "该账户暂无关联流水",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(340.dp)) {
                        items(accTxs, key = { it.id }) { tx ->
                            TransactionItemRow(
                                tx = tx,
                                category = tx.categoryId?.let { catMap[it] },
                                account = accMap[tx.accountId],
                                toAccount = tx.toAccountId?.let { accMap[it] },
                                currencySymbol = currencySymbol,
                                onClick = {
                                    inspectingAccount = null
                                    onTransactionClick(tx.id)
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun AccountCardRow(
    ab: AccountWithBalance,
    currencySymbol: String,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onToggleArchive: () -> Unit,
) {
    val ledgerColors = LocalLedgerColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CategoryIconMapper.iconForAccountType(ab.account.type),
                contentDescription = ab.account.name,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(ab.account.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    buildString {
                        append(AccountType.displayName(ab.account.type))
                        if (!ab.account.includeInAssets) append(" · 不计入总资产")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (ab.account.type == AccountType.CREDIT_CARD &&
                    (ab.account.billingDay != null || ab.account.repaymentDay != null)
                ) {
                    val creditHint = buildString {
                        ab.account.billingDay?.let { append("账单日 ${it}日") }
                        if (ab.account.billingDay != null && ab.account.repaymentDay != null) append(" · ")
                        ab.account.repaymentDay?.let { rep ->
                            val days = DateTimeUtil.daysUntilDayOfMonth(rep)
                            if (days == 0) append("今日还款日 (${rep}日)") else append("距还款 ${days} 天 (${rep}日)")
                        }
                    }
                    Text(
                        text = creditHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = MoneyUtil.formatCents(ab.currentBalance, currencySymbol),
                style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                color = if (ab.currentBalance < 0) ledgerColors.expense else MaterialTheme.colorScheme.onSurface,
            )
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = "编辑账户", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onToggleArchive) {
                Icon(
                    imageVector = if (ab.account.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive,
                    contentDescription = if (ab.account.archived) "取消归档" else "归档账户",
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun AccountEditorDialog(
    existing: AccountEntity?,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Long, Boolean, Int?, Int?) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: AccountType.EWALLET) }
    var initBalanceText by remember {
        mutableStateOf(existing?.let { MoneyUtil.centsToPlainYuan(it.initialBalance) } ?: "0.00")
    }
    var includeInAssets by remember { mutableStateOf(existing?.includeInAssets ?: true) }
    var billingDayText by remember { mutableStateOf(existing?.billingDay?.toString() ?: "") }
    var repaymentDayText by remember { mutableStateOf(existing?.repaymentDay?.toString() ?: "") }

    val types = listOf(
        AccountType.EWALLET,
        AccountType.DEBIT_CARD,
        AccountType.CREDIT_CARD,
        AccountType.CASH,
        AccountType.OTHER,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "新增账户" else "编辑账户") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("账户名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("account_name_input"),
                )
                Text("账户类型", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    types.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(AccountType.displayName(t)) },
                        )
                    }
                }
                OutlinedTextField(
                    value = initBalanceText,
                    onValueChange = { initBalanceText = it },
                    label = { Text("初始余额（信用卡欠款可填负数）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (type == AccountType.CREDIT_CARD) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = billingDayText,
                            onValueChange = { billingDayText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = { Text("账单日 (1-28)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("account_billing_day_input"),
                        )
                        OutlinedTextField(
                            value = repaymentDayText,
                            onValueChange = { repaymentDayText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = { Text("还款日 (1-28)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("account_repayment_day_input"),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("计入净资产统计")
                    Switch(checked = includeInAssets, onCheckedChange = { includeInAssets = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isNotEmpty()) {
                        val initCents = MoneyUtil.yuanStringToCents(initBalanceText) ?: 0L
                        val bDay = if (type == AccountType.CREDIT_CARD) {
                            billingDayText.toIntOrNull()?.coerceIn(1, 28)
                        } else null
                        val rDay = if (type == AccountType.CREDIT_CARD) {
                            repaymentDayText.toIntOrNull()?.coerceIn(1, 28)
                        } else null
                        onConfirm(cleanName, type, initCents, includeInAssets, bDay, rDay)
                    }
                },
                modifier = Modifier.testTag("account_save_button"),
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
