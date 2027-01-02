package com.example.quick

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.LedgerApplication
import com.example.MainActivity
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.NotificationHelper
import com.example.data.db.PaymentChannel
import com.example.data.db.TxSource
import com.example.data.db.TxType
import com.example.ui.components.CalculatorKeypad
import com.example.ui.components.CategoryIconMapper
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.QingheLedgerTheme
import kotlinx.coroutines.launch

/**
 * Lightweight floating bottom-sheet Activity for 2-second instant bookkeeping
 * from Home Screen Widget, Quick Settings Tile, or App Shortcuts.
 */
class QuickEntryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialType = intent?.getStringExtra(EXTRA_TX_TYPE) ?: TxType.EXPENSE
        val app = application as LedgerApplication
        val container = app.container

        setContent {
            val prefs by container.preferences.prefsFlow.collectAsStateWithLifecycle(
                initialValue = com.example.data.prefs.UserPrefsSnapshot(),
            )
            QingheLedgerTheme(darkThemeMode = prefs.darkThemeMode) {
                QuickEntrySheet(
                    initialType = initialType,
                    container = container,
                    onOpenFullApp = {
                        val fullIntent = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(fullIntent)
                        finish()
                    },
                    onSavedClose = { msg ->
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        QuickLedgerWidgetProvider.refreshAll(this)
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    companion object {
        const val EXTRA_TX_TYPE = "tx_type"
    }
}

@Composable
private fun QuickEntrySheet(
    initialType: String,
    container: com.example.AppContainer,
    onOpenFullApp: () -> Unit,
    onSavedClose: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val ledgerColors = LocalLedgerColors.current

    val accountsWithBal by container.repository.accountsWithBalanceFlow.collectAsStateWithLifecycle(emptyList())
    val categories by container.repository.categoriesFlow.collectAsStateWithLifecycle(emptyList())
    val templates by container.repository.quickTemplatesFlow.collectAsStateWithLifecycle(emptyList())
    val prefs by container.preferences.prefsFlow.collectAsStateWithLifecycle(com.example.data.prefs.UserPrefsSnapshot())
    val recentExpIds by container.repository.observeRecentCategoryIds(TxType.EXPENSE).collectAsStateWithLifecycle(emptyList())
    val recentIncIds by container.repository.observeRecentCategoryIds(TxType.INCOME).collectAsStateWithLifecycle(emptyList())

    val activeAccounts = remember(accountsWithBal) { accountsWithBal.map { it.account }.filter { !it.archived } }
    var txType by remember { mutableStateOf(initialType) }
    var amountExpr by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf("") }
    var selectedToAccountId by remember { mutableStateOf<String?>(null) }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedPaymentChannel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeAccounts, categories, prefs) {
        if (selectedAccountId.isBlank() && activeAccounts.isNotEmpty()) {
            selectedAccountId = prefs.defaultAccountId.ifBlank { activeAccounts.first().id }
            selectedToAccountId = activeAccounts.firstOrNull { it.id != selectedAccountId }?.id
        }
        if (selectedCategoryId == null && categories.isNotEmpty()) {
            selectedCategoryId = if (txType == TxType.INCOME) {
                prefs.defaultIncomeCategoryId.ifBlank { categories.firstOrNull { it.type == TxType.INCOME }?.id }
            } else {
                prefs.defaultExpenseCategoryId.ifBlank { categories.firstOrNull { it.type == TxType.EXPENSE }?.id }
            }
        }
    }

    val typeCategories = remember(categories, txType, recentExpIds, recentIncIds) {
        val recent = if (txType == TxType.INCOME) recentIncIds else recentExpIds
        categories.filter { it.type == txType && it.parentId == null }.sortedWith(
            compareBy<com.example.data.db.CategoryEntity> { c ->
                val i = recent.indexOf(c.id)
                if (i >= 0) i else Int.MAX_VALUE
            }.thenBy { it.sortOrder },
        )
    }

    val hasOperator = amountExpr.drop(1).any { it == '+' || it == '-' }

    fun saveNow(andAnother: Boolean) {
        val cents = MoneyUtil.evaluateExpressionToCents(amountExpr)
        if (cents == null || cents <= 0L) return
        val accId = selectedAccountId.ifBlank { activeAccounts.firstOrNull()?.id.orEmpty() }
        if (accId.isBlank()) return
        if (txType == TxType.TRANSFER && (selectedToAccountId == null || selectedToAccountId == accId)) return

        scope.launch {
            container.repository.saveTransaction(
                type = txType,
                amountCents = cents,
                accountId = accId,
                toAccountId = if (txType == TxType.TRANSFER) selectedToAccountId else null,
                categoryId = if (txType == TxType.TRANSFER) null else selectedCategoryId,
                occurredAtUtc = DateTimeUtil.nowUtcIso(),
                merchant = null,
                note = null,
                source = TxSource.MANUAL,
                paymentChannel = if (txType == TxType.TRANSFER) null else selectedPaymentChannel,
            )
            val msg = "已记一笔 ${MoneyUtil.formatCents(cents, prefs.currencySymbol)}"
            if (andAnother) {
                amountExpr = ""
            } else {
                onSavedClose(msg)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.25f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .testTag("quick_entry_sheet"),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(4.dp))
                        Text("极速快记", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onOpenFullApp) {
                            Icon(Icons.Rounded.OpenInFull, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("完整记账")
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭")
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 1-Tap Templates Strip
                    if (templates.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            templates.forEach { tpl ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        scope.launch {
                                            container.repository.logQuickTemplate(tpl)
                                            onSavedClose("已按模板「${tpl.name}」记账 ${MoneyUtil.formatCents(tpl.amount, prefs.currencySymbol)}")
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = {
                                        Text("${tpl.name} ${MoneyUtil.formatCents(tpl.amount, prefs.currencySymbol)}")
                                    },
                                )
                            }
                        }
                    }

                    // Type Segmented Control
                    val opts = listOf(TxType.EXPENSE to "支出", TxType.INCOME to "收入", TxType.TRANSFER to "转账")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        opts.forEachIndexed { idx, (typeVal, label) ->
                            SegmentedButton(
                                selected = txType == typeVal,
                                onClick = {
                                    txType = typeVal
                                    if (typeVal != TxType.TRANSFER) {
                                        selectedCategoryId = categories.firstOrNull { it.type == typeVal && it.parentId == null }?.id
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = opts.size),
                            ) {
                                Text(label)
                            }
                        }
                    }

                    // Amount Bar
                    val accentColor = when (txType) {
                        TxType.EXPENSE -> ledgerColors.expense
                        TxType.INCOME -> ledgerColors.income
                        else -> ledgerColors.transfer
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(prefs.currencySymbol, style = MaterialTheme.typography.titleLarge, color = accentColor)
                            Text(
                                text = amountExpr.ifEmpty { "0.00" },
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = if (amountExpr.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else accentColor,
                            )
                        }
                    }

                    // Horizontal Quick Account & Category Chips
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = selectedAccountId == acc.id,
                                onClick = { selectedAccountId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }

                    if (txType != TxType.TRANSFER) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PaymentChannel.selectableValues.forEach { ch ->
                                FilterChip(
                                    selected = selectedPaymentChannel == ch,
                                    onClick = { selectedPaymentChannel = if (selectedPaymentChannel == ch) null else ch },
                                    label = { Text(PaymentChannel.displayName(ch)) },
                                )
                            }
                        }
                    }

                    if (txType == TxType.TRANSFER) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            activeAccounts.filter { it.id != selectedAccountId }.forEach { acc ->
                                FilterChip(
                                    selected = selectedToAccountId == acc.id,
                                    onClick = { selectedToAccountId = acc.id },
                                    label = { Text("→ ${acc.name}") },
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            typeCategories.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategoryId == cat.id,
                                    onClick = { selectedCategoryId = cat.id },
                                    leadingIcon = {
                                        Icon(
                                            CategoryIconMapper.iconForKey(cat.icon),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    label = { Text(cat.name) },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                CalculatorKeypad(
                    expression = amountExpr,
                    hasOperator = hasOperator,
                    isEditing = false,
                    onKeyPress = { key ->
                        when (key) {
                            "=" -> {
                                val res = MoneyUtil.evaluateExpressionToCents(amountExpr)
                                if (res != null && res >= 0) amountExpr = MoneyUtil.centsToPlainYuan(res)
                            }
                            "+", "-" -> {
                                if (amountExpr.isNotEmpty() && !amountExpr.endsWith("+") && !amountExpr.endsWith("-")) {
                                    amountExpr += key
                                }
                            }
                            "." -> {
                                val lastSegment = amountExpr.split('+', '-').lastOrNull().orEmpty()
                                if (!lastSegment.contains('.')) amountExpr += if (lastSegment.isEmpty()) "0." else "."
                            }
                            else -> {
                                val lastSegment = amountExpr.split('+', '-').lastOrNull().orEmpty()
                                val dotIdx = lastSegment.indexOf('.')
                                if (dotIdx < 0 || lastSegment.length - dotIdx <= 2) amountExpr += key
                            }
                        }
                    },
                    onBackspace = { if (amountExpr.isNotEmpty()) amountExpr = amountExpr.dropLast(1) },
                    onClear = { amountExpr = "" },
                    onSaveAndAnother = { saveNow(andAnother = true) },
                    onSave = { saveNow(andAnother = false) },
                )
            }
        }
    }
}
