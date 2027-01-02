package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.data.db.AccountEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.PaymentChannel
import com.example.data.db.TagEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionTagEntity
import com.example.data.db.TxSource
import com.example.data.db.TxType
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.components.TransactionItemRow
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle
import com.example.ui.viewmodel.TransactionFilterState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    transactions: List<TransactionEntity>,
    filter: TransactionFilterState,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    tags: List<TagEntity>,
    transactionTags: List<TransactionTagEntity>,
    currencySymbol: String,
    billingCycleStartDay: Int = 1,
    hideAmounts: Boolean = false,
    onUpdateFilter: ((TransactionFilterState) -> TransactionFilterState) -> Unit,
    onResetFilter: () -> Unit,
    onEditTransaction: (String) -> Unit,
    onDeleteTransaction: (String) -> Unit,
    onMarkReimbursed: (TransactionEntity, String) -> Unit,
    onGetAlreadyRefundedCents: suspend (String) -> Long = { 0L },
    onRecordRefund: (TransactionEntity, Long, String, String?) -> Unit = { _, _, _, _ -> },
    onBatchUpdateCategory: (List<String>, String) -> Unit = { _, _ -> },
    onBatchAddTag: (List<String>, String) -> Unit = { _, _ -> },
    onBatchDeleteTransactions: (List<String>) -> Unit = { _ -> },
    onExportFilteredCsv: (suspend () -> String)? = null,
    onSelectionModeChange: (Boolean) -> Unit = {},
    onAddTransactionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    val ledgerColors = LocalLedgerColors.current
    val categoriesMap = remember(categories) { categories.associateBy { it.id } }
    val accountsMap = remember(accounts) { accounts.associateBy { it.id } }
    val tagsMap = remember(tags) { tags.associateBy { it.id } }
    val activeAccounts = remember(accounts) { accounts.filter { !it.archived } }

    val txTagsByTxId = remember(transactionTags) {
        transactionTags.groupBy({ it.transactionId }, { it.tagId })
    }
    val reimbTag = remember(tags) { tags.firstOrNull { it.name.contains("报销") } }
    val pendingReimbStats = remember(transactions, txTagsByTxId, reimbTag) {
        if (reimbTag == null) {
            0 to 0L
        } else {
            val matched = transactions.filter { tx ->
                tx.type == TxType.EXPENSE && txTagsByTxId[tx.id]?.contains(reimbTag.id) == true
            }
            matched.size to matched.sumOf { it.amount }
        }
    }

    var showFilterSheet by remember { mutableStateOf(false) }
    var inspectingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var reimbursingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var refundingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var isCalendarView by remember { mutableStateOf(false) }
    var selectedCalendarDayKey by remember { mutableStateOf<String?>(null) }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(selectionMode) {
        onSelectionModeChange(selectionMode)
    }
    var showBatchCategoryDialog by remember { mutableStateOf(false) }
    var showBatchTagDialog by remember { mutableStateOf(false) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    fun toggleSelect(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    val groupedByDay = remember(transactions) {
        transactions.groupBy { DateTimeUtil.localDayKey(it.occurredAt) }
    }
    val totalIncome = remember(transactions) {
        transactions.filter { it.type == TxType.INCOME }.sumOf { it.amount }
    }
    val totalExpense = remember(transactions) {
        val gross = transactions.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
        val refund = transactions.filter { it.type == TxType.REFUND }.sumOf { it.amount }
        gross - refund
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("transactions_screen"),
    ) {
        // Search + Month Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = filter.query,
                onValueChange = { q -> onUpdateFilter { it.copy(query = q) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transactions_search_input"),
                placeholder = { Text("搜索商家、备注、分类、金额...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (filter.query.isNotEmpty()) {
                            IconButton(onClick = { onUpdateFilter { it.copy(query = "") } }) {
                                Icon(Icons.Rounded.Close, contentDescription = "清除搜索")
                            }
                        }
                        IconButton(
                            onClick = { showFilterSheet = true },
                            modifier = Modifier.testTag("transactions_filter_button"),
                        ) {
                            Icon(Icons.Rounded.FilterList, contentDescription = "高级筛选")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )

            // Month switcher & quick type chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val cur = filter.monthPeriod ?: DateTimeUtil.currentCyclePeriod(billingCycleStartDay)
                                onUpdateFilter { it.copy(monthPeriod = DateTimeUtil.shiftMonthPeriod(cur, -1)) }
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上个周期")
                        }
                        Text(
                            text = filter.monthPeriod?.let { DateTimeUtil.formatCycleLabel(it, billingCycleStartDay) } ?: "全部时间",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        IconButton(
                            onClick = {
                                val cur = filter.monthPeriod ?: DateTimeUtil.currentCyclePeriod(billingCycleStartDay)
                                onUpdateFilter { it.copy(monthPeriod = DateTimeUtil.shiftMonthPeriod(cur, 1)) }
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "下个周期")
                        }
                    }
                }

                FilterChip(
                    selected = filter.monthPeriod == null,
                    onClick = {
                        onUpdateFilter {
                            it.copy(
                                monthPeriod = if (it.monthPeriod == null) {
                                    DateTimeUtil.currentCyclePeriod(billingCycleStartDay)
                                } else null,
                            )
                        }
                    },
                    label = { Text("全部时间") },
                )
                FilterChip(
                    selected = filter.type == TxType.EXPENSE,
                    onClick = {
                        onUpdateFilter { it.copy(type = if (it.type == TxType.EXPENSE) null else TxType.EXPENSE) }
                    },
                    label = { Text("支出") },
                )
                FilterChip(
                    selected = filter.type == TxType.INCOME,
                    onClick = {
                        onUpdateFilter { it.copy(type = if (it.type == TxType.INCOME) null else TxType.INCOME) }
                    },
                    label = { Text("收入") },
                )
                FilterChip(
                    selected = filter.type == TxType.REFUND,
                    onClick = {
                        onUpdateFilter { it.copy(type = if (it.type == TxType.REFUND) null else TxType.REFUND) }
                    },
                    label = { Text("退款") },
                )
                FilterChip(
                    selected = filter.type == TxType.TRANSFER,
                    onClick = {
                        onUpdateFilter { it.copy(type = if (it.type == TxType.TRANSFER) null else TxType.TRANSFER) }
                    },
                    label = { Text("转账") },
                )
                if (reimbTag != null) {
                    val isReimbFiltered = filter.tagId == reimbTag.id
                    FilterChip(
                        selected = isReimbFiltered,
                        onClick = {
                            onUpdateFilter { it.copy(tagId = if (isReimbFiltered) null else reimbTag.id) }
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Receipt, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            Text(
                                if (pendingReimbStats.first > 0) {
                                    "待报销 ${MoneyUtil.formatCents(pendingReimbStats.second, currencySymbol)}"
                                } else {
                                    "可报销"
                                },
                            )
                        },
                        modifier = Modifier.testTag("filter_reimbursable_chip"),
                    )
                }
                FilterChip(
                    selected = filter.sortByAmountDesc,
                    onClick = {
                        onUpdateFilter { it.copy(sortByAmountDesc = !it.sortByAmountDesc) }
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(if (filter.sortByAmountDesc) "金额↓" else "时间↓") },
                    modifier = Modifier.testTag("transactions_sort_chip"),
                )
                if (onExportFilteredCsv != null && transactions.isNotEmpty()) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            scope.launch {
                                val csv = withContext(Dispatchers.IO) { onExportFilteredCsv() }
                                val file = withContext(Dispatchers.IO) {
                                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                                    File(dir, "qinghe_filtered_${DateTimeUtil.formatBackupTimestamp()}.csv").apply {
                                        writeText(csv, Charsets.UTF_8)
                                    }
                                }
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(intent, "导出筛选账单 CSV"))
                            }
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.IosShare, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("导出筛选") },
                        modifier = Modifier.testTag("export_filtered_csv_btn"),
                    )
                }
            }

            // Summary strip + List/Calendar Toggle + Batch Select Toggle
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                border = cardBorder,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "共 ${transactions.size} 笔",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = if (hideAmounts) "收 ****" else "收 ${MoneyUtil.formatCents(totalIncome, currencySymbol)}",
                                style = MoneyBodyTextStyle,
                                color = ledgerColors.income,
                            )
                            Text(
                                text = if (hideAmounts) "净支 ****" else "净支 ${MoneyUtil.formatCents(totalExpense, currencySymbol)}",
                                style = MoneyBodyTextStyle,
                                color = ledgerColors.expense,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selectionMode,
                            onClick = {
                                selectionMode = !selectionMode
                                if (!selectionMode) selectedIds = emptySet()
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(if (selectionMode) "完成" else "多选") },
                            modifier = Modifier.testTag("toggle_batch_select_btn"),
                        )
                        SingleChoiceSegmentedButtonRow {
                            SegmentedButton(
                                selected = !isCalendarView,
                                onClick = { isCalendarView = false },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                icon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.FormatListBulleted,
                                        contentDescription = "列表视图",
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                modifier = Modifier.testTag("view_mode_list"),
                            ) {
                                Text("列表", style = MaterialTheme.typography.labelMedium)
                            }
                            SegmentedButton(
                                selected = isCalendarView,
                                onClick = {
                                    isCalendarView = true
                                    if (filter.monthPeriod == null) {
                                        onUpdateFilter {
                                            it.copy(monthPeriod = DateTimeUtil.currentCyclePeriod(billingCycleStartDay))
                                        }
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                icon = {
                                    Icon(
                                        Icons.Rounded.CalendarMonth,
                                        contentDescription = "日历视图",
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                modifier = Modifier.testTag("view_mode_calendar"),
                            ) {
                                Text("日历", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        val displayedGroupedByDay = remember(groupedByDay, isCalendarView, selectedCalendarDayKey) {
            if (isCalendarView && selectedCalendarDayKey != null) {
                groupedByDay.filterKeys { it == selectedCalendarDayKey }
            } else {
                groupedByDay
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = if (selectionMode) 24.dp else 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isCalendarView) {
                item {
                    val calMonth = filter.monthPeriod ?: DateTimeUtil.currentCyclePeriod(billingCycleStartDay)
                    MonthLedgerCalendarCard(
                        monthPeriod = calMonth,
                        groupedByDay = groupedByDay,
                        selectedDayKey = selectedCalendarDayKey,
                        onSelectDay = { key ->
                            selectedCalendarDayKey = if (selectedCalendarDayKey == key) null else key
                        },
                    )
                }
            }

            if (displayedGroupedByDay.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        title = if (isCalendarView && selectedCalendarDayKey != null) "当日暂无账单" else "没有符合条件的账单",
                        subtitle = if (isCalendarView && selectedCalendarDayKey != null) {
                            "再次点击该日期可查看整期明细，或直接记一笔。"
                        } else {
                            "调整筛选条件或切换周期，也可以立即记录一笔新账单。"
                        },
                        actionLabel = if (filter.query.isNotEmpty() || filter.accountId != null || filter.categoryId != null || filter.tagId != null) {
                            "重置筛选"
                        } else {
                            "记一笔"
                        },
                        onAction = {
                            if (filter.query.isNotEmpty() || filter.accountId != null || filter.categoryId != null || filter.tagId != null) {
                                onResetFilter()
                            } else {
                                onAddTransactionClick()
                            }
                        },
                    )
                }
            } else {
                displayedGroupedByDay.forEach { (dayKey, dayTxs) ->
                    item(key = dayKey) {
                        val (dayExpense, dayIncome) = remember(dayTxs) {
                            var exp = 0L
                            var ref = 0L
                            var inc = 0L
                            for (t in dayTxs) {
                                when (t.type) {
                                    TxType.EXPENSE -> exp += t.amount
                                    TxType.REFUND -> ref += t.amount
                                    TxType.INCOME -> inc += t.amount
                                }
                            }
                            (exp - ref) to inc
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            border = cardBorder,
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = DateTimeUtil.formatDayHeader(dayKey),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (dayIncome > 0) {
                                            Text(
                                                text = if (hideAmounts) "+****" else "+${MoneyUtil.formatCents(dayIncome, currencySymbol)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = ledgerColors.income,
                                            )
                                        }
                                        if (dayExpense > 0) {
                                            Text(
                                                text = if (hideAmounts) "-****" else "-${MoneyUtil.formatCents(dayExpense, currencySymbol)}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = ledgerColors.expense,
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                dayTxs.forEachIndexed { idx, tx ->
                                    key(tx.id) {
                                    if (selectionMode) {
                                        TransactionItemRow(
                                            tx = tx,
                                            category = tx.categoryId?.let { categoriesMap[it] },
                                            account = accountsMap[tx.accountId],
                                            toAccount = tx.toAccountId?.let { accountsMap[it] },
                                            currencySymbol = currencySymbol,
                                            selectionMode = true,
                                            selected = tx.id in selectedIds,
                                            hideAmounts = hideAmounts,
                                            onClick = { toggleSelect(tx.id) },
                                            onLongClick = null,
                                        )
                                    } else {
                                        val dismissState = rememberSwipeToDismissBoxState()
                                        LaunchedEffect(dismissState.currentValue) {
                                            when (dismissState.currentValue) {
                                                SwipeToDismissBoxValue.EndToStart -> {
                                                    onDeleteTransaction(tx.id)
                                                    dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                                                }
                                                SwipeToDismissBoxValue.StartToEnd -> {
                                                    onEditTransaction(tx.id)
                                                    dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                                                }
                                                SwipeToDismissBoxValue.Settled -> Unit
                                            }
                                        }
                                        SwipeToDismissBox(
                                            state = dismissState,
                                            backgroundContent = {
                                                val dir = dismissState.dismissDirection
                                                val bgColor = when (dir) {
                                                    SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                                                    SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primaryContainer
                                                    else -> MaterialTheme.colorScheme.surface
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(bgColor)
                                                        .padding(horizontal = 20.dp),
                                                    contentAlignment = if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                                        Alignment.CenterStart
                                                    } else {
                                                        Alignment.CenterEnd
                                                    },
                                                ) {
                                                    if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(
                                                                Icons.Rounded.Edit,
                                                                contentDescription = "编辑",
                                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            )
                                                            Spacer(Modifier.width(6.dp))
                                                            Text("编辑", color = MaterialTheme.colorScheme.onPrimaryContainer)
                                                        }
                                                    } else if (dir == SwipeToDismissBoxValue.EndToStart) {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Text("删除", color = MaterialTheme.colorScheme.onErrorContainer)
                                                            Spacer(Modifier.width(6.dp))
                                                            Icon(
                                                                Icons.Rounded.DeleteOutline,
                                                                contentDescription = "删除",
                                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                            )
                                                        }
                                                    }
                                                }
                                            },
                                        ) {
                                            Box(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                                                TransactionItemRow(
                                                    tx = tx,
                                                    category = tx.categoryId?.let { categoriesMap[it] },
                                                    account = accountsMap[tx.accountId],
                                                    toAccount = tx.toAccountId?.let { accountsMap[it] },
                                                    currencySymbol = currencySymbol,
                                                    selectionMode = false,
                                                    selected = false,
                                                    hideAmounts = hideAmounts,
                                                    onClick = { inspectingTx = tx },
                                                    onLongClick = {
                                                        selectionMode = true
                                                        selectedIds = setOf(tx.id)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    if (idx < dayTxs.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                        )
                                    }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectionMode) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("batch_action_bar"),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            selectedIds = if (selectedIds.size == transactions.size) {
                                emptySet()
                            } else {
                                transactions.map { it.id }.toSet()
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("全选(${selectedIds.size})")
                    }
                    Row {
                        TextButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { showBatchCategoryDialog = true },
                            modifier = Modifier.testTag("batch_category_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("改分类")
                        }
                        if (tags.isNotEmpty()) {
                            TextButton(
                                enabled = selectedIds.isNotEmpty(),
                                onClick = { showBatchTagDialog = true },
                                modifier = Modifier.testTag("batch_tag_btn"),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("打标签")
                            }
                        }
                        TextButton(
                            enabled = selectedIds.isNotEmpty(),
                            onClick = { showBatchDeleteConfirm = true },
                            modifier = Modifier.testTag("batch_delete_btn"),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(2.dp))
                            Text("删除", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(onDismissRequest = { showFilterSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("多维筛选", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = {
                        onResetFilter()
                        showFilterSheet = false
                    }) {
                        Text("重置全部")
                    }
                }

                Text("按账户", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    accounts.forEach { acc ->
                        FilterChip(
                            selected = filter.accountId == acc.id,
                            onClick = {
                                onUpdateFilter { it.copy(accountId = if (it.accountId == acc.id) null else acc.id) }
                            },
                            label = { Text(acc.name) },
                        )
                    }
                }

                Text("按分类", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.filter { it.parentId == null }.forEach { cat ->
                        FilterChip(
                            selected = filter.categoryId == cat.id,
                            onClick = {
                                onUpdateFilter { it.copy(categoryId = if (it.categoryId == cat.id) null else cat.id) }
                            },
                            label = { Text(cat.name) },
                        )
                    }
                }

                if (tags.isNotEmpty()) {
                    Text("按标签", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tags.forEach { tag ->
                            FilterChip(
                                selected = filter.tagId == tag.id,
                                onClick = {
                                    onUpdateFilter { it.copy(tagId = if (it.tagId == tag.id) null else tag.id) }
                                },
                                label = { Text("#${tag.name}") },
                            )
                        }
                    }
                }

                Text("按支付方式（渠道）", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaymentChannel.selectableValues.forEach { ch ->
                        FilterChip(
                            selected = filter.paymentChannel == ch,
                            onClick = {
                                onUpdateFilter { it.copy(paymentChannel = if (it.paymentChannel == ch) null else ch) }
                            },
                            label = { Text(PaymentChannel.displayName(ch)) },
                        )
                    }
                }

                Text("按来源", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        TxSource.MANUAL,
                        TxSource.NOTIFICATION,
                        TxSource.SMS,
                        TxSource.SHARE_TEXT,
                        TxSource.RECURRING,
                        TxSource.IMPORT_CSV,
                    ).forEach { src ->
                        FilterChip(
                            selected = filter.source == src,
                            onClick = {
                                onUpdateFilter { it.copy(source = if (it.source == src) null else src) }
                            },
                            label = { Text(TxSource.displayName(src)) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    inspectingTx?.let { tx ->
        val cat = tx.categoryId?.let { categoriesMap[it] }
        val acc = accountsMap[tx.accountId]
        val toAcc = tx.toAccountId?.let { accountsMap[it] }
        val txTagNames = txTagsByTxId[tx.id].orEmpty().mapNotNull { tagsMap[it]?.name }
        val isPendingReimb = reimbTag != null && txTagsByTxId[tx.id]?.contains(reimbTag.id) == true

        AlertDialog(
            onDismissRequest = { inspectingTx = null },
            title = {
                Text(
                    text = when (tx.type) {
                        TxType.TRANSFER -> "内部互转详情"
                        TxType.INCOME -> "收入详情 · ${cat?.name ?: ""}"
                        TxType.REFUND -> "退款详情 · ${cat?.name ?: ""}"
                        else -> "支出详情 · ${cat?.name ?: ""}"
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = MoneyUtil.formatCents(tx.amount, currencySymbol),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("时间：${DateTimeUtil.formatLocalDateTime(tx.occurredAt)}")
                    if (tx.type == TxType.TRANSFER) {
                        Text("转出：${acc?.name ?: "-"} → 转入：${toAcc?.name ?: "-"}")
                    } else {
                        Text("账户：${acc?.name ?: "-"}")
                        if (!tx.paymentChannel.isNullOrBlank()) {
                            Text("支付方式：${PaymentChannel.displayName(tx.paymentChannel)}")
                        }
                    }
                    if (!tx.merchant.isNullOrBlank()) Text("商家：${tx.merchant}")
                    if (!tx.note.isNullOrBlank()) Text("备注：${tx.note}")
                    if (txTagNames.isNotEmpty()) Text("标签：${txTagNames.joinToString(" ") { "#$it" }}")
                    Text("来源：${TxSource.displayName(tx.source)}")
                    if (tx.type == TxType.EXPENSE) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(
                                onClick = {
                                    inspectingTx = null
                                    refundingTx = tx
                                },
                                modifier = Modifier.testTag("tx_refund_btn"),
                            ) {
                                Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("原路退款")
                            }
                            TextButton(
                                onClick = {
                                    inspectingTx = null
                                    reimbursingTx = tx
                                },
                                modifier = Modifier.testTag("tx_mark_reimbursed_btn"),
                            ) {
                                Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (isPendingReimb) "标记已报销" else "报销入账")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        inspectingTx = null
                        onEditTransaction(tx.id)
                    },
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("编辑")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        inspectingTx = null
                        onDeleteTransaction(tx.id)
                    },
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }

    refundingTx?.let { tx ->
        var alreadyRefunded by remember(tx.id) { mutableStateOf(0L) }
        LaunchedEffect(tx.id) {
            alreadyRefunded = onGetAlreadyRefundedCents(tx.id)
        }
        val remainingCents = (tx.amount - alreadyRefunded).coerceAtLeast(0L)
        var refundAmountText by remember(tx.id, remainingCents) {
            mutableStateOf(MoneyUtil.centsToPlainYuan(remainingCents))
        }
        var receiveAccountId by remember(tx.id) {
            mutableStateOf(
                activeAccounts.find { it.id == tx.accountId }?.id
                    ?: activeAccounts.firstOrNull()?.id.orEmpty(),
            )
        }
        var refundNote by remember(tx.id) { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { refundingTx = null },
            title = { Text("原路退款冲减") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "原支出 ${MoneyUtil.formatCents(tx.amount, currencySymbol)}" +
                            if (alreadyRefunded > 0) "（已退 ${MoneyUtil.formatCents(alreadyRefunded, currencySymbol)}，剩余可退 ${MoneyUtil.formatCents(remainingCents, currencySymbol)}）"
                            else "。退款将退回账户余额，并在统计和预算中冲减对应支出，不虚增收入。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = refundAmountText,
                        onValueChange = { refundAmountText = it },
                        label = { Text("退款金额 ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("refund_amount_input"),
                    )
                    Text("退回账户", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = receiveAccountId == acc.id,
                                onClick = { receiveAccountId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = refundNote,
                        onValueChange = { refundNote = it },
                        label = { Text("退款备注（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = MoneyUtil.yuanStringToCents(refundAmountText)
                        if (cents != null && cents > 0L && receiveAccountId.isNotBlank()) {
                            onRecordRefund(tx, cents, receiveAccountId, refundNote.takeIf { it.isNotBlank() })
                            refundingTx = null
                        }
                    },
                    modifier = Modifier.testTag("confirm_refund_btn"),
                ) { Text("确认退款") }
            },
            dismissButton = {
                TextButton(onClick = { refundingTx = null }) { Text("取消") }
            },
        )
    }

    reimbursingTx?.let { tx ->
        var receiveAccountId by remember(tx.id) {
            mutableStateOf(
                activeAccounts.find { it.id == tx.accountId }?.id
                    ?: activeAccounts.firstOrNull()?.id.orEmpty(),
            )
        }
        AlertDialog(
            onDismissRequest = { reimbursingTx = null },
            title = { Text("确认报销入账") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "将按标准会计费用冲减原则，自动生成一笔 ${MoneyUtil.formatCents(tx.amount, currencySymbol)} 的「报销冲抵」退款记录（关联原支出分类，不虚增收入与支出），并清除「可报销」待结算标签。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("选择收款账户", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = receiveAccountId == acc.id,
                                onClick = { receiveAccountId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (receiveAccountId.isNotBlank()) {
                            onMarkReimbursed(tx, receiveAccountId)
                            reimbursingTx = null
                        }
                    },
                ) { Text("确认入账") }
            },
            dismissButton = {
                TextButton(onClick = { reimbursingTx = null }) { Text("取消") }
            },
        )
    }

    if (showBatchCategoryDialog) {
        val expenseCats = remember(categories) { categories.filter { it.type == TxType.EXPENSE } }
        var pickedCatId by remember { mutableStateOf(expenseCats.firstOrNull()?.id.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showBatchCategoryDialog = false },
            title = { Text("批量修改分类 (${selectedIds.size} 笔)") },
            text = {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    expenseCats.forEach { cat ->
                        FilterChip(
                            selected = pickedCatId == cat.id,
                            onClick = { pickedCatId = cat.id },
                            label = { Text(cat.name) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (pickedCatId.isNotBlank()) {
                            onBatchUpdateCategory(selectedIds.toList(), pickedCatId)
                            showBatchCategoryDialog = false
                            selectionMode = false
                            selectedIds = emptySet()
                        }
                    },
                ) { Text("应用修改") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchCategoryDialog = false }) { Text("取消") }
            },
        )
    }

    if (showBatchTagDialog) {
        var pickedTagId by remember { mutableStateOf(tags.firstOrNull()?.id.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showBatchTagDialog = false },
            title = { Text("批量添加标签 (${selectedIds.size} 笔)") },
            text = {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tags.forEach { tag ->
                        FilterChip(
                            selected = pickedTagId == tag.id,
                            onClick = { pickedTagId = tag.id },
                            label = { Text("#${tag.name}") },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (pickedTagId.isNotBlank()) {
                            onBatchAddTag(selectedIds.toList(), pickedTagId)
                            showBatchTagDialog = false
                            selectionMode = false
                            selectedIds = emptySet()
                        }
                    },
                ) { Text("添加标签") }
            },
            dismissButton = {
                TextButton(onClick = { showBatchTagDialog = false }) { Text("取消") }
            },
        )
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("确认批量删除") },
            text = { Text("确定删除选中的 ${selectedIds.size} 笔账单吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onBatchDeleteTransactions(selectedIds.toList())
                        showBatchDeleteConfirm = false
                        selectionMode = false
                        selectedIds = emptySet()
                    },
                ) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun MonthLedgerCalendarCard(
    monthPeriod: String,
    groupedByDay: Map<String, List<TransactionEntity>>,
    selectedDayKey: String?,
    onSelectDay: (String) -> Unit,
) {
    val ledgerColors = LocalLedgerColors.current
    val parts = monthPeriod.split("-")
    val year = parts.getOrNull(0)?.toIntOrNull() ?: Calendar.getInstance().get(Calendar.YEAR)
    val month = (parts.getOrNull(1)?.toIntOrNull() ?: 1)
    val cal = remember(year, month) {
        Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, 1)
        }
    }
    val daysCount = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    // Monday = 0 .. Sunday = 6
    val leadingBlanks = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7

    val maxDayExpense = remember(groupedByDay) {
        groupedByDay.values.maxOfOrNull { dayList ->
            dayList.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
        }?.coerceAtLeast(1L) ?: 1L
    }

    val totalCells = leadingBlanks + daysCount
    val rowCount = (totalCells + 6) / 7
    val weekdays = listOf("一", "二", "三", "四", "五", "六", "日")

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.testTag("calendar_ledger_grid"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdays.forEach { w ->
                    Text(
                        text = w,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            for (r in 0 until rowCount) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (c in 0 until 7) {
                        val cellIdx = r * 7 + c
                        val dayNum = cellIdx - leadingBlanks + 1
                        if (dayNum < 1 || dayNum > daysCount) {
                            Spacer(modifier = Modifier.weight(1f).height(52.dp))
                        } else {
                            val dayKey = String.format(Locale.US, "%04d-%02d-%02d", year, month, dayNum)
                            val dayTxs = groupedByDay[dayKey].orEmpty()
                            val dayExpense = dayTxs.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
                            val dayIncome = dayTxs.filter { it.type == TxType.INCOME }.sumOf { it.amount }
                            val isSelected = selectedDayKey == dayKey
                            val intensity = if (dayExpense > 0) {
                                (dayExpense.toFloat() / maxDayExpense.toFloat()).coerceIn(0.12f, 0.35f)
                            } else {
                                0f
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            isSelected -> MaterialTheme.colorScheme.primaryContainer
                                            intensity > 0f -> ledgerColors.expense.copy(alpha = intensity)
                                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                                        },
                                    )
                                    .border(
                                        width = if (isSelected) 1.5.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable { onSelectDay(dayKey) }
                                    .padding(horizontal = 2.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = dayNum.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected || dayTxs.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                )
                                if (dayExpense > 0) {
                                    Text(
                                        text = "-${MoneyUtil.centsToPlainYuan(dayExpense).substringBefore(".")}",
                                        fontSize = 9.sp,
                                        lineHeight = 10.sp,
                                        color = ledgerColors.expense,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip,
                                    )
                                } else if (dayIncome > 0) {
                                    Text(
                                        text = "+${MoneyUtil.centsToPlainYuan(dayIncome).substringBefore(".")}",
                                        fontSize = 9.sp,
                                        lineHeight = 10.sp,
                                        color = ledgerColors.income,
                                        maxLines = 1,
                                        overflow = TextOverflow.Clip,
                                    )
                                } else {
                                    Spacer(Modifier.height(10.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
