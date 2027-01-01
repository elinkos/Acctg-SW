package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.data.db.AccountType
import com.example.data.db.CategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TxType
import com.example.data.repo.AccountWithBalance
import com.example.data.repo.BudgetStatus
import com.example.ui.components.CategoryDonutChart
import com.example.ui.components.CategoryIconMapper
import com.example.ui.components.CategorySlice
import com.example.ui.components.DailyCashflowPoint
import com.example.ui.components.DailyTrendBarChart
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.components.MonthlyCyclePoint
import com.example.ui.components.MonthlyTrendChart
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle
import com.example.ui.theme.MoneyTitleTextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar

private data class BasePeriodStatsUi(
    val monthTxs: List<TransactionEntity> = emptyList(),
    val totalIncome: Long = 0L,
    val totalExpense: Long = 0L,
    val dailyPoints: List<DailyCashflowPoint> = emptyList(),
    val sixCyclePoints: List<MonthlyCyclePoint> = emptyList(),
    val selectedYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    val annualSummary: Triple<Long, Long, Long> = Triple(0L, 0L, 0L),
)

@Composable
fun StatisticsScreen(
    monthPeriod: String,
    allTransactions: List<TransactionEntity>,
    categories: List<CategoryEntity>,
    accountsWithBalance: List<AccountWithBalance>,
    budgets: List<BudgetStatus>,
    currencySymbol: String,
    billingCycleStartDay: Int = 1,
    onShiftMonth: (Int) -> Unit,
    onCategoryDrillDown: (String) -> Unit,
    onOpenBudgets: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ledgerColors = LocalLedgerColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    var statType by remember { mutableStateOf(TxType.EXPENSE) }
    var selectedSliceId by remember(monthPeriod, statType) { mutableStateOf<String?>(null) }

    val baseStats by produceState(
        initialValue = BasePeriodStatsUi(),
        allTransactions,
        monthPeriod,
        billingCycleStartDay,
    ) {
        value = withContext(Dispatchers.Default) {
            val (startUtc, endUtc) = DateTimeUtil.cycleRangeUtcIso(monthPeriod, billingCycleStartDay)
            val monthTxs = allTransactions.filter { it.occurredAt in startUtc..endUtc }

            val totalIncome = monthTxs.filter { it.type == TxType.INCOME }.sumOf { it.amount }
            val grossExpense = monthTxs.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
            val totalRefund = monthTxs.filter { it.type == TxType.REFUND }.sumOf { it.amount }
            val totalExpense = (grossExpense - totalRefund).coerceAtLeast(0L)

            val startMs = DateTimeUtil.parseUtcIsoToMillis(startUtc)
            val endMs = DateTimeUtil.parseUtcIsoToMillis(endUtc)
            val byDayKey = monthTxs.groupBy { DateTimeUtil.localDayKey(it.occurredAt) }
            val cal = Calendar.getInstance().apply { timeInMillis = startMs }
            val dailyPoints = mutableListOf<DailyCashflowPoint>()
            var guard = 0
            while (cal.timeInMillis <= endMs && guard < 32) {
                val dayKey = DateTimeUtil.localDayKey(DateTimeUtil.formatUtcIso(cal.timeInMillis))
                val list = byDayKey[dayKey].orEmpty()
                val exp = (list.filter { it.type == TxType.EXPENSE }.sumOf { it.amount } -
                    list.filter { it.type == TxType.REFUND }.sumOf { it.amount }).coerceAtLeast(0L)
                val inc = list.filter { it.type == TxType.INCOME }.sumOf { it.amount }
                dailyPoints += DailyCashflowPoint(
                    day = cal.get(Calendar.DAY_OF_MONTH),
                    expenseCents = exp,
                    incomeCents = inc,
                )
                cal.add(Calendar.DAY_OF_YEAR, 1)
                guard++
            }

            val cycleRanges = (-5..0).map { offset ->
                val p = DateTimeUtil.shiftMonthPeriod(monthPeriod, offset)
                val (s, e) = DateTimeUtil.cycleRangeUtcIso(p, billingCycleStartDay)
                Triple(p, s, e)
            }
            val selectedYear = monthPeriod.substringBefore("-").toIntOrNull()
                ?: Calendar.getInstance().get(Calendar.YEAR)
            val (ys, ye) = DateTimeUtil.yearRangeUtcIso(selectedYear)

            val cycleExp = LongArray(cycleRanges.size)
            val cycleInc = LongArray(cycleRanges.size)
            var yIncome = 0L
            var yGrossExp = 0L
            var yRefund = 0L

            // Single pass over allTransactions for 6-month trend and annual summary
            allTransactions.forEach { tx ->
                val occ = tx.occurredAt
                if (occ in ys..ye) {
                    when (tx.type) {
                        TxType.INCOME -> yIncome += tx.amount
                        TxType.EXPENSE -> yGrossExp += tx.amount
                        TxType.REFUND -> yRefund += tx.amount
                    }
                }
                for (i in cycleRanges.indices) {
                    val (_, s, e) = cycleRanges[i]
                    if (occ in s..e) {
                        when (tx.type) {
                            TxType.INCOME -> cycleInc[i] += tx.amount
                            TxType.EXPENSE -> cycleExp[i] += tx.amount
                            TxType.REFUND -> cycleExp[i] -= tx.amount
                        }
                    }
                }
            }

            val sixCyclePoints = cycleRanges.mapIndexed { i, (p, _, _) ->
                val m = p.substringAfter("-").toIntOrNull() ?: 1
                MonthlyCyclePoint(
                    periodLabel = "${m}月",
                    expenseCents = cycleExp[i].coerceAtLeast(0L),
                    incomeCents = cycleInc[i],
                )
            }
            val yExpense = (yGrossExp - yRefund).coerceAtLeast(0L)

            BasePeriodStatsUi(
                monthTxs = monthTxs,
                totalIncome = totalIncome,
                totalExpense = totalExpense,
                dailyPoints = dailyPoints,
                sixCyclePoints = sixCyclePoints,
                selectedYear = selectedYear,
                annualSummary = Triple(yIncome, yExpense, yIncome - yExpense),
            )
        }
    }

    val categorySlices by produceState(
        initialValue = emptyList<CategorySlice>(),
        baseStats.monthTxs,
        categories,
        statType,
        primaryColor,
    ) {
        value = withContext(Dispatchers.Default) {
            val monthTxs = baseStats.monthTxs
            val catMap = categories.associateBy { it.id }
            if (statType == TxType.EXPENSE) {
                val netByRoot = mutableMapOf<String, Long>()
                monthTxs.forEach { tx ->
                    if (tx.type == TxType.EXPENSE || tx.type == TxType.REFUND) {
                        val cat = tx.categoryId?.let { catMap[it] }
                        val rootId = cat?.parentId ?: cat?.id ?: "uncategorized"
                        val delta = if (tx.type == TxType.EXPENSE) tx.amount else -tx.amount
                        netByRoot[rootId] = (netByRoot[rootId] ?: 0L) + delta
                    }
                }
                val positiveEntries = netByRoot.entries.filter { it.value > 0L }
                val total = positiveEntries.sumOf { it.value }
                if (total <= 0L) emptyList()
                else positiveEntries.map { (rootCatId, sum) ->
                    val cat = catMap[rootCatId]
                    CategorySlice(
                        categoryId = rootCatId,
                        name = cat?.name ?: "未分类",
                        color = CategoryIconMapper.parseColor(cat?.color, primaryColor),
                        amountCents = sum,
                        percentage = sum.toFloat() / total.toFloat(),
                    )
                }.sortedByDescending { it.amountCents }
            } else {
                val filtered = monthTxs.filter { it.type == TxType.INCOME }
                val total = filtered.sumOf { it.amount }
                if (total <= 0L) emptyList()
                else filtered.groupBy { tx ->
                    val cat = tx.categoryId?.let { catMap[it] }
                    cat?.parentId ?: cat?.id ?: "uncategorized"
                }.entries.map { (rootCatId, list) ->
                    val cat = catMap[rootCatId]
                    val sum = list.sumOf { it.amount }
                    CategorySlice(
                        categoryId = rootCatId,
                        name = cat?.name ?: "未分类",
                        color = CategoryIconMapper.parseColor(cat?.color, primaryColor),
                        amountCents = sum,
                        percentage = sum.toFloat() / total.toFloat(),
                    )
                }.sortedByDescending { it.amountCents }
            }
        }
    }

    val totalIncome = baseStats.totalIncome
    val totalExpense = baseStats.totalExpense
    val dailyPoints = baseStats.dailyPoints
    val sixCyclePoints = baseStats.sixCyclePoints
    val selectedYear = baseStats.selectedYear
    val annualSummary = baseStats.annualSummary

    val totalAssets = remember(accountsWithBalance) {
        accountsWithBalance.filter { !it.account.archived && it.account.includeInAssets && it.currentBalance > 0 }
            .sumOf { it.currentBalance }
    }
    val totalLiabilities = remember(accountsWithBalance) {
        accountsWithBalance.filter { !it.account.archived && it.account.includeInAssets && it.currentBalance < 0 }
            .sumOf { kotlin.math.abs(it.currentBalance) }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("statistics_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Month Header + Totals
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                tonalElevation = 1.dp,
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { onShiftMonth(-1) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "上个月")
                        }
                        Text(
                            text = DateTimeUtil.formatCycleLabel(monthPeriod, billingCycleStartDay),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        IconButton(onClick = { onShiftMonth(1) }) {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "下个周期")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("净支出", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(MoneyUtil.formatCents(totalExpense, currencySymbol), style = MoneyTitleTextStyle, color = ledgerColors.expense)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("总收入", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(MoneyUtil.formatCents(totalIncome, currencySymbol), style = MoneyTitleTextStyle, color = ledgerColors.income)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("结余", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                MoneyUtil.formatCents(totalIncome - totalExpense, currencySymbol, showPositiveSign = true),
                                style = MoneyTitleTextStyle,
                            )
                        }
                    }
                }
            }
        }

        // Daily Trend Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                tonalElevation = 1.dp,
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("周期每日收支趋势", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    DailyTrendBarChart(points = dailyPoints, currencySymbol = currencySymbol)
                }
            }
        }

        // 6-Cycle Multi-Month Trend & Annual Overview
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                tonalElevation = 1.dp,
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("近 6 期收支趋势对比", style = MaterialTheme.typography.titleMedium)
                    MonthlyTrendChart(points = sixCyclePoints, currencySymbol = currencySymbol)
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                tonalElevation = 1.dp,
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${selectedYear} 年度收支总览", style = MaterialTheme.typography.titleMedium)
                        val savingsRate = if (annualSummary.first > 0) {
                            (((annualSummary.first - annualSummary.second) * 100f) / annualSummary.first).toInt()
                        } else 0
                        Text(
                            text = if (annualSummary.first > 0) "储蓄率 ${savingsRate}%" else "暂无年度收入",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("年度净支出", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(MoneyUtil.formatCents(annualSummary.second, currencySymbol), style = MoneyBodyTextStyle, color = ledgerColors.expense)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("年度总收入", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(MoneyUtil.formatCents(annualSummary.first, currencySymbol), style = MoneyBodyTextStyle, color = ledgerColors.income)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("年度结余", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                MoneyUtil.formatCents(annualSummary.third, currencySymbol, showPositiveSign = true),
                                style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                    }
                }
            }
        }

        // Category Breakdown Donut Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                tonalElevation = 1.dp,
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("分类占比", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = statType == TxType.EXPENSE,
                                onClick = { statType = TxType.EXPENSE },
                                label = { Text("支出") },
                            )
                            FilterChip(
                                selected = statType == TxType.INCOME,
                                onClick = { statType = TxType.INCOME },
                                label = { Text("收入") },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    if (categorySlices.isEmpty()) {
                        EmptyLedgerCard(
                            title = "本月暂无${if (statType == TxType.EXPENSE) "支出" else "收入"}数据",
                            subtitle = "新增记录后将在此处生成分类占比环形图与排行。",
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CategoryDonutChart(
                                slices = categorySlices,
                                totalCents = if (statType == TxType.EXPENSE) totalExpense else totalIncome,
                                currencySymbol = currencySymbol,
                                centerLabel = if (statType == TxType.EXPENSE) "月度总支出" else "月度总收入",
                                selectedCategoryId = selectedSliceId,
                                onSelectCategory = { selectedSliceId = it },
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        categorySlices.forEach { slice ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (slice.categoryId != "uncategorized") {
                                            onCategoryDrillDown(slice.categoryId)
                                        }
                                    }
                                    .padding(vertical = 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(slice.color),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = slice.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${(slice.percentage * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = MoneyUtil.formatCents(slice.amountCents, currencySymbol),
                                        style = MoneyBodyTextStyle,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { slice.percentage.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = slice.color,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Budget Execution Card
        if (budgets.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier.clickable(onClick = onOpenBudgets),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    tonalElevation = 1.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("预算执行情况", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(10.dp))
                        budgets.forEach { bs ->
                            val pct = (bs.ratio * 100).toInt()
                            val barColor = when {
                                bs.ratio >= 1f -> ledgerColors.expense
                                bs.ratio >= 0.8f -> ledgerColors.warning
                                else -> MaterialTheme.colorScheme.primary
                            }
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(bs.category?.name ?: "月度总预算", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${MoneyUtil.formatCents(bs.spent, currencySymbol)} / ${MoneyUtil.formatCents(bs.budget.amount, currencySymbol)} (${pct}%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = barColor,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { bs.ratio.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = barColor,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Account Assets & Liabilities Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                tonalElevation = 1.dp,
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("账户资产与负债", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("总资产", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(MoneyUtil.formatCents(totalAssets, currencySymbol), style = MoneyTitleTextStyle, color = ledgerColors.income)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("总负债", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(MoneyUtil.formatCents(totalLiabilities, currencySymbol), style = MoneyTitleTextStyle, color = ledgerColors.expense)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    accountsWithBalance.filter { !it.account.archived }.forEach { ab ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = CategoryIconMapper.iconForAccountType(ab.account.type),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(ab.account.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        AccountType.displayName(ab.account.type),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                text = MoneyUtil.formatCents(ab.currentBalance, currencySymbol),
                                style = MoneyBodyTextStyle,
                                color = if (ab.currentBalance < 0) ledgerColors.expense else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}
