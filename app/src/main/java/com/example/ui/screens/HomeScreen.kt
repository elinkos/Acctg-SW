package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.data.db.AccountEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.QuickTemplateEntity
import com.example.data.db.RecurringBillEntity
import com.example.data.db.SavingsGoalEntity
import com.example.ui.components.CategoryIconMapper
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.components.TransactionItemRow
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle
import com.example.ui.theme.MoneyHeroTextStyle
import com.example.ui.theme.MoneyTitleTextStyle
import com.example.ui.viewmodel.HomeSummaryUi

@Composable
fun HomeScreen(
    summary: HomeSummaryUi,
    categoriesMap: Map<String, CategoryEntity>,
    accountsMap: Map<String, AccountEntity>,
    quickTemplates: List<QuickTemplateEntity>,
    savingsGoals: List<SavingsGoalEntity> = emptyList(),
    currencySymbol: String,
    billingCycleStartDay: Int = 1,
    hideAmounts: Boolean = false,
    onToggleHideAmounts: () -> Unit = {},
    onAddTransactionClick: () -> Unit,
    onLogTemplate: (QuickTemplateEntity) -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenCandidates: () -> Unit,
    onOpenRecurring: () -> Unit,
    onConfirmRecurring: (RecurringBillEntity) -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenSavingsGoals: () -> Unit = {},
    onOpenAllTransactions: () -> Unit,
    onTransactionClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ledgerColors = LocalLedgerColors.current
    val previewHero = if (LocalInspectionMode.current) painterResource(R.drawable.img_wallet_hero) else null
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    val activeGoals = remember(savingsGoals) {
        savingsGoals.filter { !it.completed && it.savedAmount < it.targetAmount }.take(2)
            .ifEmpty { savingsGoals.take(2) }
    }
    fun maskAmount(formatted: String): String = if (hideAmounts) "****" else formatted

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Brand Header + Privacy Toggle
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "青禾记账",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = DateTimeUtil.formatCycleLabel(summary.monthPeriod, billingCycleStartDay),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onToggleHideAmounts,
                    modifier = Modifier.testTag("home_privacy_toggle"),
                ) {
                    Icon(
                        imageVector = if (hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (hideAmounts) "显示金额" else "隐藏金额",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Hero Monthly Overview Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = R.drawable.img_wallet_hero,
                        contentDescription = null,
                        placeholder = previewHero,
                        error = previewHero,
                        modifier = Modifier.matchParentSize(),
                        contentScale = ContentScale.Crop,
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0xD9113D2E),
                                        Color(0xEA0D2E23),
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "${DateTimeUtil.formatCycleLabel(summary.monthPeriod, billingCycleStartDay)} · 本期支出",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFFD4EDE3),
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = maskAmount(MoneyUtil.formatCents(summary.monthExpense, currencySymbol)),
                                    style = MoneyHeroTextStyle,
                                    color = Color.White,
                                    modifier = Modifier.testTag("home_month_expense"),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.14f),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.End,
                                ) {
                                    Text(
                                        text = "净资产",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFD4EDE3),
                                    )
                                    Text(
                                        text = maskAmount(MoneyUtil.formatCents(summary.netWorth, currencySymbol)),
                                        style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "本月收入",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFA7D7C5),
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = maskAmount(MoneyUtil.formatCents(summary.monthIncome, currencySymbol)),
                                    style = MoneyTitleTextStyle,
                                    color = Color(0xFF86EFAC),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "本月结余",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFA7D7C5),
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = maskAmount(MoneyUtil.formatCents(summary.monthNet, currencySymbol, showPositiveSign = true)),
                                    style = MoneyTitleTextStyle,
                                    color = Color.White,
                                )
                            }
                        }

                        // Monthly Budget Bar
                        Spacer(modifier = Modifier.height(16.dp))
                        val totalBudget = summary.totalBudgetStatus
                        if (totalBudget != null) {
                            val pct = (totalBudget.ratio * 100).toInt()
                            val barColor = when {
                                totalBudget.ratio >= 1f -> Color(0xFFFCA5A5)
                                totalBudget.ratio >= 0.8f -> Color(0xFFFCD34D)
                                else -> Color(0xFF6EE7B7)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .clickable(onClick = onOpenBudgets)
                                    .padding(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (hideAmounts) "本月预算剩余 ****" else "本月预算剩余 ${MoneyUtil.formatCents(totalBudget.remaining, currencySymbol)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "${pct}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = barColor,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { totalBudget.ratio.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = barColor,
                                    trackColor = Color.White.copy(alpha = 0.2f),
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.10f))
                                    .clickable(onClick = onOpenBudgets)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "尚未设置本月总预算，点击规划支出上限",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFD4EDE3),
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "去设置预算",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1-Tap Quick Templates Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "闪电快记（点一下直接入账）",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    TextButton(
                        onClick = onOpenTemplates,
                        modifier = Modifier.testTag("home_manage_templates"),
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("管理")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickTemplates.forEach { tpl ->
                        Surface(
                            onClick = { onLogTemplate(tpl) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            border = cardBorder,
                            modifier = Modifier.testTag("home_template_${tpl.name}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = tpl.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = maskAmount(MoneyUtil.formatCents(tpl.amount, currencySymbol)),
                                    style = MoneyBodyTextStyle,
                                    color = ledgerColors.expense,
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = onOpenTemplates,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "+ 新增模板",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Quick Action Row: Candidate Box + Budgets + Recurring
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_candidates_entry"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = cardBorder,
                    onClick = onOpenCandidates,
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Inbox,
                                contentDescription = "候选账单箱",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "候选账单",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                            )
                            Text(
                                text = if (summary.pendingCandidateCount > 0) "${summary.pendingCandidateCount} 笔待确认" else "自动/粘贴补记",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (summary.pendingCandidateCount > 0) {
                                    ledgerColors.warning
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (summary.pendingCandidateCount > 0) {
                            Badge { Text(summary.pendingCandidateCount.toString()) }
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_recurring_entry"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = cardBorder,
                    onClick = onOpenRecurring,
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EventRepeat,
                                contentDescription = "周期账单",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "周期账单",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                            )
                            Text(
                                text = if (summary.dueRecurringBills.isNotEmpty()) "${summary.dueRecurringBills.size} 笔即将到期" else "房租/订阅提醒",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (summary.dueRecurringBills.isNotEmpty()) {
                                    ledgerColors.warning
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Due Recurring Bills Banner
        if (summary.dueRecurringBills.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = ledgerColors.warningContainer,
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = ledgerColors.warning,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "周期账单到期提醒",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        summary.dueRecurringBills.take(2).forEach { bill ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bill.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${MoneyUtil.formatCents(bill.amount, currencySymbol)} · 到期 ${DateTimeUtil.formatLocalDate(bill.nextDueAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FilledTonalButton(onClick = { onConfirmRecurring(bill) }) {
                                    Text("一键入账")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Savings Goals Preview Card
        if (activeGoals.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_savings_goals_card"),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = cardBorder,
                    onClick = onOpenSavingsGoals,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Savings,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("攒钱目标进度", style = MaterialTheme.typography.titleSmall)
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "查看攒钱目标",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        activeGoals.forEach { goal ->
                            val ratio = if (goal.targetAmount > 0) {
                                (goal.savedAmount.toFloat() / goal.targetAmount.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            val accent = CategoryIconMapper.parseColor(goal.color, MaterialTheme.colorScheme.primary)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(goal.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        text = if (hideAmounts) "${(ratio * 100).toInt()}%" else "${MoneyUtil.formatCents(goal.savedAmount, currencySymbol)} / ${MoneyUtil.formatCents(goal.targetAmount, currencySymbol)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = accent,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Transactions Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "最近账单",
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = onOpenAllTransactions) {
                    Text("查看全部")
                }
            }
        }

        if (summary.recentTransactions.isEmpty()) {
            item {
                EmptyLedgerCard(
                    title = "还没有记录第一笔账单",
                    subtitle = "点击右下角「记一笔」，3 秒完成消费记录，或开启支付通知自动捕获。",
                    actionLabel = "立即记一笔",
                    onAction = onAddTransactionClick,
                )
            }
        } else {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    border = cardBorder,
                ) {
                    Column {
                        summary.recentTransactions.forEachIndexed { idx, tx ->
                            TransactionItemRow(
                                tx = tx,
                                category = tx.categoryId?.let { categoriesMap[it] },
                                account = accountsMap[tx.accountId],
                                toAccount = tx.toAccountId?.let { accountsMap[it] },
                                currencySymbol = currencySymbol,
                                hideAmounts = hideAmounts,
                                onClick = { onTransactionClick(tx.id) },
                            )
                            if (idx < summary.recentTransactions.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
