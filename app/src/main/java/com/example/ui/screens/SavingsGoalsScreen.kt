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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.MoneyUtil
import com.example.data.db.SavingsGoalEntity
import com.example.ui.components.CategoryIconMapper
import com.example.ui.components.EmptyLedgerCard
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle
import com.example.ui.theme.MoneyTitleTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsGoalsScreen(
    goals: List<SavingsGoalEntity>,
    currencySymbol: String,
    onSaveGoal: (SavingsGoalEntity?, String, Long, Long, String?, String, String?) -> Unit,
    onDeleteGoal: (String) -> Unit,
    onContributeGoal: (String, Long) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val ledgerColors = LocalLedgerColors.current
    val primaryColor = MaterialTheme.colorScheme.primary
    var editingGoal by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var contributingGoal by remember { mutableStateOf<Pair<SavingsGoalEntity, Boolean>?>(null) } // goal to isDeposit

    val totalSaved = remember(goals) { goals.sumOf { it.savedAmount } }
    val totalTarget = remember(goals) { goals.sumOf { it.targetAmount } }
    val completedCount = remember(goals) { goals.count { it.completed || it.savedAmount >= it.targetAmount } }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("攒钱目标") },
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
                    editingGoal = null
                    showCreateDialog = true
                },
                modifier = Modifier.testTag("add_goal_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新增攒钱目标")
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("savings_goals_screen"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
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
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                "累计已攒",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                MoneyUtil.formatCents(totalSaved, currencySymbol),
                                style = MoneyTitleTextStyle,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "总目标 ${MoneyUtil.formatCents(totalTarget, currencySymbol)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                "已达成 $completedCount / ${goals.size} 个目标",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }

            if (goals.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        title = "还没有攒钱目标",
                        subtitle = "无论是应急备用金、旅行基金还是数码心愿单，点击右下角「+」开始规划。",
                        actionLabel = "创建第一个目标",
                        onAction = {
                            editingGoal = null
                            showCreateDialog = true
                        },
                    )
                }
            } else {
                items(goals, key = { it.id }) { goal ->
                    val ratio = if (goal.targetAmount > 0) {
                        (goal.savedAmount.toFloat() / goal.targetAmount.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val pct = if (goal.targetAmount > 0) ((goal.savedAmount * 100) / goal.targetAmount).toInt() else 0
                    val done = goal.completed || goal.savedAmount >= goal.targetAmount
                    val accent = CategoryIconMapper.parseColor(goal.color, primaryColor)

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (done) Icons.Rounded.Verified else Icons.Rounded.Savings,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(goal.name, style = MaterialTheme.typography.titleMedium)
                                            if (done) {
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    "已达成",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ledgerColors.income,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                        val sub = buildString {
                                            append("${pct}%")
                                            if (!goal.deadlineUtc.isNullOrBlank()) append(" · 截止 ${goal.deadlineUtc}")
                                        }
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Row {
                                    IconButton(onClick = {
                                        editingGoal = goal
                                        showCreateDialog = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "编辑目标", modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(onClick = { onDeleteGoal(goal.id) }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除目标",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }

                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                                color = if (done) ledgerColors.income else accent,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${MoneyUtil.formatCents(goal.savedAmount, currencySymbol)} / ${MoneyUtil.formatCents(goal.targetAmount, currencySymbol)}",
                                    style = MoneyBodyTextStyle,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { contributingGoal = goal to false },
                                        enabled = goal.savedAmount > 0,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(2.dp))
                                        Text("取出")
                                    }
                                    FilledTonalButton(
                                        onClick = { contributingGoal = goal to true },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("goal_deposit_${goal.name}"),
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(2.dp))
                                        Text("存入")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        GoalEditorDialog(
            existing = editingGoal,
            currencySymbol = currencySymbol,
            onDismiss = { showCreateDialog = false },
            onSave = { name, targetCents, savedCents, deadline, color ->
                onSaveGoal(editingGoal, name, targetCents, savedCents, deadline, color, editingGoal?.accountId)
                showCreateDialog = false
            },
        )
    }

    contributingGoal?.let { (goal, isDeposit) ->
        var amountText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { contributingGoal = null },
            title = { Text("${if (isDeposit) "存入" else "取出"} · ${goal.name}") },
            text = {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("金额 ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("goal_delta_input"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = MoneyUtil.yuanStringToCents(amountText)
                        if (cents != null && cents > 0) {
                            onContributeGoal(goal.id, if (isDeposit) cents else -cents)
                            contributingGoal = null
                        }
                    },
                    modifier = Modifier.testTag("goal_delta_confirm"),
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { contributingGoal = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun GoalEditorDialog(
    existing: SavingsGoalEntity?,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onSave: (String, Long, Long, String?, String) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var targetText by remember {
        mutableStateOf(existing?.let { MoneyUtil.centsToPlainYuan(it.targetAmount) } ?: "")
    }
    var savedText by remember {
        mutableStateOf(existing?.let { MoneyUtil.centsToPlainYuan(it.savedAmount) } ?: "0.00")
    }
    var deadlineText by remember { mutableStateOf(existing?.deadlineUtc ?: "") }
    val palette = listOf("#1B5E4A", "#0284C7", "#7C3AED", "#D97706", "#DC2626", "#0D9488")
    var selectedColor by remember { mutableStateOf(existing?.color ?: palette.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "新建攒钱目标" else "编辑攒钱目标") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("目标名称（如 应急备用金 / 旅行）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("goal_name_input"),
                )
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = { Text("目标金额 ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("goal_target_input"),
                )
                OutlinedTextField(
                    value = savedText,
                    onValueChange = { savedText = it },
                    label = { Text("当前已攒 ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = deadlineText,
                    onValueChange = { deadlineText = it },
                    label = { Text("目标日期（可选，如 2026-12-31）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    palette.forEach { hex ->
                        val c = CategoryIconMapper.parseColor(hex, MaterialTheme.colorScheme.primary)
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(c)
                                .clickable { selectedColor = hex }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selectedColor == hex) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surface),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleanName = name.trim()
                    val target = MoneyUtil.yuanStringToCents(targetText)
                    val saved = MoneyUtil.yuanStringToCents(savedText) ?: 0L
                    if (cleanName.isNotEmpty() && target != null && target > 0L) {
                        onSave(
                            cleanName,
                            target,
                            saved.coerceAtLeast(0L),
                            deadlineText.trim().takeIf { it.isNotEmpty() },
                            selectedColor,
                        )
                    }
                },
                modifier = Modifier.testTag("goal_save_btn"),
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
