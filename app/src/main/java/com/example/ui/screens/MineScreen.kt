package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Badge
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.MoneyUtil
import com.example.ui.theme.MoneyTitleTextStyle

@Composable
fun MineScreen(
    netWorthCents: Long,
    currencySymbol: String,
    pendingCandidateCount: Int,
    appLockEnabled: Boolean,
    notificationCaptureEnabled: Boolean,
    hideAmounts: Boolean = false,
    onOpenAccounts: () -> Unit,
    onOpenCategoriesTags: () -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenBudgets: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenSavingsGoals: () -> Unit,
    onOpenCandidates: () -> Unit,
    onOpenImportExport: () -> Unit,
    onOpenAutoCaptureSettings: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("mine_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            "青禾记账 · 本地账本",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "数据仅保存在您的设备中，支持多端格式备份",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            "当前净资产",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                        Text(
                            if (hideAmounts) "****" else MoneyUtil.formatCents(netWorthCents, currencySymbol),
                            style = MoneyTitleTextStyle,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        item {
            MenuSectionCard(title = "账本管理") {
                MenuItemRow(
                    icon = Icons.Rounded.AccountBalanceWallet,
                    title = "账户管理",
                    subtitle = "现金、储蓄卡、信用卡与电子钱包",
                    testTag = "menu_accounts",
                    onClick = onOpenAccounts,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                MenuItemRow(
                    icon = Icons.Rounded.Category,
                    title = "分类与标签",
                    subtitle = "一/二级分类自定义、安全迁移与标签",
                    testTag = "menu_categories",
                    onClick = onOpenCategoriesTags,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                MenuItemRow(
                    icon = Icons.Rounded.PieChart,
                    title = "预算管理",
                    subtitle = "月度总预算、分类预算与 80%/100% 预警",
                    testTag = "menu_budgets",
                    onClick = onOpenBudgets,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                MenuItemRow(
                    icon = Icons.Rounded.EventRepeat,
                    title = "周期账单",
                    subtitle = "房租、订阅、还款到期提醒与一键入账",
                    testTag = "menu_recurring",
                    onClick = onOpenRecurring,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                MenuItemRow(
                    icon = Icons.Rounded.Bolt,
                    title = "快捷记账模板",
                    subtitle = "常用账单 1 秒入账、桌面小组件联动",
                    testTag = "menu_templates",
                    onClick = onOpenTemplates,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                MenuItemRow(
                    icon = Icons.Rounded.Savings,
                    title = "攒钱目标",
                    subtitle = "心愿单进度条、存入取出与目标追踪",
                    testTag = "menu_savings_goals",
                    onClick = onOpenSavingsGoals,
                )
            }
        }

        item {
            MenuSectionCard(title = "半自动记账与数据") {
                MenuItemRow(
                    icon = Icons.Rounded.Inbox,
                    title = "候选账单箱与抓取日志",
                    subtitle = "通知/短信/粘贴解析、一键确认与排查日志",
                    badgeCount = pendingCandidateCount,
                    testTag = "menu_candidates",
                    onClick = onOpenCandidates,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                MenuItemRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "自动记账设置",
                    subtitle = if (notificationCaptureEnabled) "通知监听已开启" else "引导开启支付通知/可选短信解析",
                    testTag = "menu_auto_capture",
                    onClick = onOpenAutoCaptureSettings,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                MenuItemRow(
                    icon = Icons.AutoMirrored.Rounded.Rule,
                    title = "商户记忆与解析规则",
                    subtitle = "管理商户自动分类账户规则与自定义正则",
                    testTag = "menu_rules",
                    onClick = onOpenRules,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                MenuItemRow(
                    icon = Icons.Rounded.ImportExport,
                    title = "导入导出与备份",
                    subtitle = "JSON 全量备份、微信/支付宝 CSV、本地快照与 WebDAV",
                    testTag = "menu_import_export",
                    onClick = onOpenImportExport,
                )
            }
        }

        item {
            MenuSectionCard(title = "安全与偏好") {
                MenuItemRow(
                    icon = Icons.Rounded.Lock,
                    title = "安全与偏好设置",
                    subtitle = if (appLockEnabled) "应用锁已开启 · 生物识别/密码" else "应用锁、默认账户、深色主题、隐私政策",
                    testTag = "menu_security",
                    onClick = onOpenSecuritySettings,
                )
            }
        }
    }
}

@Composable
private fun MenuSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun MenuItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeCount: Int = 0,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (badgeCount > 0) {
            Badge { Text(badgeCount.toString()) }
            Spacer(modifier = Modifier.width(8.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
