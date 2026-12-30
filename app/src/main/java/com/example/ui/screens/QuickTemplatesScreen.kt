package com.example.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import com.example.core.MoneyUtil
import com.example.data.db.AccountEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.QuickTemplateEntity
import com.example.data.db.TxType
import com.example.ui.components.CategoryIconMapper
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickTemplatesScreen(
    templates: List<QuickTemplateEntity>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    currencySymbol: String,
    onLogTemplate: (QuickTemplateEntity) -> Unit,
    onSaveTemplate: (
        existing: QuickTemplateEntity?,
        name: String,
        type: String,
        amountCents: Long,
        accountId: String,
        toAccountId: String?,
        categoryId: String?,
        merchant: String?,
        note: String?,
    ) -> Unit,
    onDeleteTemplate: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val ledgerColors = LocalLedgerColors.current
    val activeAccounts = remember(accounts) { accounts.filter { !it.archived } }
    val accountsMap = remember(accounts) { accounts.associateBy { it.id } }
    val categoriesMap = remember(categories) { categories.associateBy { it.id } }

    var editingTemplate by remember { mutableStateOf<QuickTemplateEntity?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("快捷记账模板") },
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
                    editingTemplate = null
                    showEditDialog = true
                },
                modifier = Modifier.testTag("add_template_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新建模板")
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("quick_templates_screen"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "高频消费（如早咖啡、通勤、工作餐）可设为模板。在首页、悬浮快记弹窗或桌面小组件点击即可 1 秒入账。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (templates.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        title = "还没有快捷记账模板",
                        subtitle = "点击右下角「+」创建常用账单模板，实现一键秒记。",
                        actionLabel = "新建模板",
                        onAction = {
                            editingTemplate = null
                            showEditDialog = true
                        },
                    )
                }
            } else {
                items(templates, key = { it.id }) { tpl ->
                    val cat = tpl.categoryId?.let { categoriesMap[it] }
                    val acc = accountsMap[tpl.accountId]
                    val toAcc = tpl.toAccountId?.let { accountsMap[it] }
                    val catColor = CategoryIconMapper.parseColor(cat?.color, MaterialTheme.colorScheme.primary)
                    val amountColor = when (tpl.type) {
                        TxType.INCOME -> ledgerColors.income
                        TxType.TRANSFER -> ledgerColors.transfer
                        else -> ledgerColors.expense
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(catColor.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (tpl.type == TxType.TRANSFER) Icons.Rounded.Bolt else CategoryIconMapper.iconForKey(cat?.icon),
                                    contentDescription = null,
                                    tint = catColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tpl.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = buildString {
                                        if (tpl.type == TxType.TRANSFER) {
                                            append("${acc?.name ?: "-"} → ${toAcc?.name ?: "-"}")
                                        } else {
                                            append(cat?.name ?: "未分类")
                                            append(" · ")
                                            append(acc?.name ?: "-")
                                        }
                                        if (tpl.useCount > 0) append(" · 已用 ${tpl.useCount} 次")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = MoneyUtil.formatCents(tpl.amount, currencySymbol),
                                    style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                                    color = amountColor,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FilledTonalButton(
                                        onClick = { onLogTemplate(tpl) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        modifier = Modifier.testTag("template_log_${tpl.name}"),
                                    ) {
                                        Text("记一笔", style = MaterialTheme.typography.labelMedium)
                                    }
                                    IconButton(
                                        onClick = {
                                            editingTemplate = tpl
                                            showEditDialog = true
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "编辑模板", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { onDeleteTemplate(tpl.id) },
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除模板",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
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

    if (showEditDialog) {
        var name by remember(editingTemplate) { mutableStateOf(editingTemplate?.name.orEmpty()) }
        var txType by remember(editingTemplate) { mutableStateOf(editingTemplate?.type ?: TxType.EXPENSE) }
        var amountInput by remember(editingTemplate) {
            mutableStateOf(editingTemplate?.let { MoneyUtil.centsToPlainYuan(it.amount) }.orEmpty())
        }
        var accountId by remember(editingTemplate, activeAccounts) {
            mutableStateOf(editingTemplate?.accountId ?: activeAccounts.firstOrNull()?.id.orEmpty())
        }
        var toAccountId by remember(editingTemplate, activeAccounts) {
            mutableStateOf(editingTemplate?.toAccountId ?: activeAccounts.firstOrNull { it.id != accountId }?.id)
        }
        var categoryId by remember(editingTemplate, categories, txType) {
            mutableStateOf(
                editingTemplate?.categoryId
                    ?: categories.firstOrNull { it.type == txType && it.parentId == null }?.id,
            )
        }
        var merchant by remember(editingTemplate) { mutableStateOf(editingTemplate?.merchant.orEmpty()) }
        var note by remember(editingTemplate) { mutableStateOf(editingTemplate?.note.orEmpty()) }

        val typeCats = remember(categories, txType) {
            categories.filter { it.type == txType && it.parentId == null }
        }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text(if (editingTemplate == null) "新建快捷模板" else "编辑快捷模板") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("模板名称（如：早咖啡）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val opts = listOf(TxType.EXPENSE to "支出", TxType.INCOME to "收入", TxType.TRANSFER to "转账")
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        opts.forEachIndexed { idx, (typeVal, label) ->
                            SegmentedButton(
                                selected = txType == typeVal,
                                onClick = {
                                    txType = typeVal
                                    if (typeVal != TxType.TRANSFER) {
                                        categoryId = categories.firstOrNull { it.type == typeVal && it.parentId == null }?.id
                                    } else if (toAccountId == null || toAccountId == accountId) {
                                        toAccountId = activeAccounts.firstOrNull { it.id != accountId }?.id
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = opts.size),
                            ) {
                                Text(label)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text("金额（元）") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("账户", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = accountId == acc.id,
                                onClick = { accountId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                    if (txType == TxType.TRANSFER) {
                        Text("转入账户", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            activeAccounts.filter { it.id != accountId }.forEach { acc ->
                                FilterChip(
                                    selected = toAccountId == acc.id,
                                    onClick = { toAccountId = acc.id },
                                    label = { Text(acc.name) },
                                )
                            }
                        }
                    } else {
                        Text("分类", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            typeCats.forEach { cat ->
                                FilterChip(
                                    selected = categoryId == cat.id,
                                    onClick = { categoryId = cat.id },
                                    label = { Text(cat.name) },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it },
                        label = { Text("默认商家（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("默认备注（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = MoneyUtil.evaluateExpressionToCents(amountInput)
                        if (name.isBlank() || cents == null || cents <= 0L || accountId.isBlank()) {
                            Toast.makeText(context, "请填写模板名称、有效金额和账户", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (txType == TxType.TRANSFER && (toAccountId.isNullOrBlank() || toAccountId == accountId)) {
                            Toast.makeText(context, "请选择不同的转入账户", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        onSaveTemplate(
                            editingTemplate,
                            name.trim(),
                            txType,
                            cents,
                            accountId,
                            if (txType == TxType.TRANSFER) toAccountId else null,
                            if (txType == TxType.TRANSFER) null else categoryId,
                            merchant.trim().ifBlank { null },
                            note.trim().ifBlank { null },
                        )
                        showEditDialog = false
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("取消") }
            },
        )
    }
}
