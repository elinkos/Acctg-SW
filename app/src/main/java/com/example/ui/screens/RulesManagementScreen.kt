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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.autocapture.DefaultParsingRules
import com.example.autocapture.ParsingRule
import com.example.autocapture.ParsingRuleSet
import com.example.core.UuidV7
import com.example.data.db.AccountEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.MerchantRuleEntity
import com.example.data.db.TxType
import com.example.ui.components.EmptyLedgerCard

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesManagementScreen(
    merchantRules: List<MerchantRuleEntity>,
    categories: List<CategoryEntity>,
    accounts: List<AccountEntity>,
    parsingRuleSet: ParsingRuleSet,
    onSaveMerchantRule: (MerchantRuleEntity?, String, String, String) -> Unit,
    onDeleteMerchantRule: (String) -> Unit,
    onToggleParsingRule: (String, Boolean) -> Unit,
    onAddCustomParsingRule: (ParsingRule) -> Unit,
    onDeleteParsingRule: (String) -> Unit,
    onNavigateBack: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingMerchantRule by remember { mutableStateOf<MerchantRuleEntity?>(null) }
    var showMerchantDialog by remember { mutableStateOf(false) }
    var showCustomRegexDialog by remember { mutableStateOf(false) }

    val categoriesMap = remember(categories) { categories.associateBy { it.id } }
    val accountsMap = remember(accounts) { accounts.associateBy { it.id } }
    val activeAccounts = remember(accounts) { accounts.filter { !it.archived } }
    val builtInRuleIds = remember { DefaultParsingRules.defaultRuleSet.rules.map { it.id }.toSet() }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("商户记忆与解析规则") },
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
                    if (selectedTab == 0) {
                        editingMerchantRule = null
                        showMerchantDialog = true
                    } else {
                        showCustomRegexDialog = true
                    }
                },
                modifier = Modifier.testTag("add_rule_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新增规则")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("rules_management_screen"),
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("商户记忆 (${merchantRules.size})") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("正则解析 (${parsingRuleSet.rules.size})") },
                )
            }

            if (selectedTab == 0) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (merchantRules.isEmpty()) {
                        item {
                            EmptyLedgerCard(
                                title = "暂无商户记忆规则",
                                subtitle = "记账时输入商家名称会自动记住偏好的分类与账户，也可点右下角提前配置。",
                                actionLabel = "添加商户规则",
                                onAction = {
                                    editingMerchantRule = null
                                    showMerchantDialog = true
                                },
                            )
                        }
                    } else {
                        items(merchantRules, key = { it.id }) { rule ->
                            val catName = categoriesMap[rule.categoryId]?.name ?: "未指定分类"
                            val accName = accountsMap[rule.accountId]?.name ?: "默认账户"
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
                                        Text(rule.merchantKey, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "$catName · $accName · 已命中 ${rule.hitCount} 次",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = {
                                        editingMerchantRule = rule
                                        showMerchantDialog = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "编辑商户规则", modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { onDeleteMerchantRule(rule.id) }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除商户规则",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(parsingRuleSet.rules, key = { it.id }) { rule ->
                        val isCustom = rule.id !in builtInRuleIds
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
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(rule.name, style = MaterialTheme.typography.titleSmall)
                                        if (isCustom) {
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                "自定义",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    Text(
                                        "关键词：${rule.keywordHints.joinToString("、")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        "金额正则：${rule.amountRegex}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                if (isCustom) {
                                    IconButton(onClick = { onDeleteParsingRule(rule.id) }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除自定义规则",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { onToggleParsingRule(rule.id, it) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMerchantDialog) {
        var merchantKey by remember { mutableStateOf(editingMerchantRule?.merchantKey ?: "") }
        var pickedCatId by remember {
            mutableStateOf(
                editingMerchantRule?.categoryId
                    ?: categories.firstOrNull { it.type == TxType.EXPENSE }?.id.orEmpty(),
            )
        }
        var pickedAccId by remember {
            mutableStateOf(
                editingMerchantRule?.accountId
                    ?: activeAccounts.firstOrNull()?.id.orEmpty(),
            )
        }
        AlertDialog(
            onDismissRequest = { showMerchantDialog = false },
            title = { Text(if (editingMerchantRule == null) "新增商户记忆规则" else "编辑商户记忆规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = merchantKey,
                        onValueChange = { merchantKey = it },
                        label = { Text("商户名称或关键词") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("merchant_rule_key_input"),
                    )
                    Text("默认分类", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        categories.filter { it.parentId == null }.forEach { cat ->
                            FilterChip(
                                selected = pickedCatId == cat.id,
                                onClick = { pickedCatId = cat.id },
                                label = { Text(cat.name) },
                            )
                        }
                    }
                    Text("默认账户", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        activeAccounts.forEach { acc ->
                            FilterChip(
                                selected = pickedAccId == acc.id,
                                onClick = { pickedAccId = acc.id },
                                label = { Text(acc.name) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (merchantKey.isNotBlank() && pickedCatId.isNotBlank() && pickedAccId.isNotBlank()) {
                            onSaveMerchantRule(editingMerchantRule, merchantKey, pickedCatId, pickedAccId)
                            showMerchantDialog = false
                        }
                    },
                    modifier = Modifier.testTag("merchant_rule_save_btn"),
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showMerchantDialog = false }) { Text("取消") }
            },
        )
    }

    if (showCustomRegexDialog) {
        var ruleName by remember { mutableStateOf("") }
        var keywordsRaw by remember { mutableStateOf("") }
        var amountRegex by remember { mutableStateOf("""(?:消费|付款|¥|￥)\s*([0-9]+(?:\.[0-9]{1,2})?)元?""") }
        var merchantRegex by remember { mutableStateOf("""(?:商户|在)[：:\s]*([^\s，,。；;]{2,20})""") }
        var txType by remember { mutableStateOf("expense") }
        var sampleText by remember { mutableStateOf("") }

        val regexValid = remember(amountRegex) {
            runCatching { Regex(amountRegex) }.isSuccess
        }

        AlertDialog(
            onDismissRequest = { showCustomRegexDialog = false },
            title = { Text("新增自定义解析规则") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ruleName,
                        onValueChange = { ruleName = it },
                        label = { Text("规则名称（如 校园卡消费）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("custom_rule_name_input"),
                    )
                    OutlinedTextField(
                        value = keywordsRaw,
                        onValueChange = { keywordsRaw = it },
                        label = { Text("触发关键词（空格或逗号分隔）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = amountRegex,
                        onValueChange = { amountRegex = it },
                        label = { Text("金额正则（第1捕获组为金额）") },
                        isError = !regexValid,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = merchantRegex,
                        onValueChange = { merchantRegex = it },
                        label = { Text("商户正则（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("expense" to "支出", "income" to "收入", "auto" to "自动").forEach { (k, lbl) ->
                            FilterChip(
                                selected = txType == k,
                                onClick = { txType = k },
                                label = { Text(lbl) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = sampleText,
                        onValueChange = { sampleText = it },
                        label = { Text("即时验证文本（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (sampleText.isNotBlank() && regexValid) {
                        val m = Regex(amountRegex).find(sampleText)?.groupValues?.getOrNull(1)
                        Text(
                            text = if (m != null) "匹配成功：金额 = $m" else "当前文本未命中金额正则",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (m != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = ruleName.isNotBlank() && regexValid && amountRegex.isNotBlank(),
                    onClick = {
                        val kws = keywordsRaw.split(",", "，", " ", "、").map { it.trim() }.filter { it.isNotEmpty() }
                        val rule = ParsingRule(
                            id = "custom_${UuidV7.generate().take(8)}",
                            name = ruleName.trim(),
                            enabled = true,
                            keywordHints = kws,
                            excludeKeywords = listOf("验证码", "动态码"),
                            amountRegex = amountRegex.trim(),
                            merchantRegex = merchantRegex.trim().takeIf { it.isNotEmpty() },
                            txType = txType,
                            baseConfidence = 0.85f,
                        )
                        onAddCustomParsingRule(rule)
                        showCustomRegexDialog = false
                    },
                    modifier = Modifier.testTag("custom_rule_save_btn"),
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomRegexDialog = false }) { Text("取消") }
            },
        )
    }
}
