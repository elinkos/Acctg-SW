package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.MoneyUtil
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyBodyTextStyle
import kotlin.math.atan2
import kotlin.math.hypot

data class DailyCashflowPoint(
    val day: Int,
    val expenseCents: Long,
    val incomeCents: Long,
)

data class CategorySlice(
    val categoryId: String,
    val name: String,
    val color: Color,
    val amountCents: Long,
    val percentage: Float,
)

data class MonthlyCyclePoint(
    val periodLabel: String,
    val expenseCents: Long,
    val incomeCents: Long,
)

@Composable
fun DailyTrendBarChart(
    points: List<DailyCashflowPoint>,
    currencySymbol: String = "¥",
    modifier: Modifier = Modifier,
) {
    val ledgerColors = LocalLedgerColors.current
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    var selectedIndex by remember(points) { mutableStateOf<Int?>(null) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(points) {
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val selected = selectedIndex?.let { points.getOrNull(it) }
            if (selected != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                ) {
                    Text(
                        text = "${selected.day}日 · 支 ${MoneyUtil.formatCents(selected.expenseCents, currencySymbol)} · 收 ${MoneyUtil.formatCents(selected.incomeCents, currencySymbol)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else {
                Text(
                    text = "点击柱状图查看单日明细",
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor.copy(alpha = 0.75f),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(color = ledgerColors.expense, label = "支出")
                Spacer(modifier = Modifier.width(12.dp))
                LegendDot(color = ledgerColors.income, label = "收入")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.isEmpty() || size.width <= 0) return@detectTapGestures
                        val slot = size.width.toFloat() / points.size.toFloat()
                        val idx = (offset.x / slot).toInt().coerceIn(0, points.lastIndex)
                        selectedIndex = if (selectedIndex == idx) null else idx
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val chartBottom = h - 18f
            val chartHeight = (chartBottom - 8f).coerceAtLeast(10f)
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

            drawLine(gridColor, Offset(0f, chartBottom), Offset(w, chartBottom), strokeWidth = 2f)
            drawLine(
                color = gridColor,
                start = Offset(0f, chartBottom - chartHeight / 2f),
                end = Offset(w, chartBottom - chartHeight / 2f),
                strokeWidth = 1.2f,
                pathEffect = dash,
            )

            if (points.isEmpty()) return@Canvas
            val maxVal = points.maxOf { maxOf(it.expenseCents, it.incomeCents) }.coerceAtLeast(100L)
            val slotWidth = w / points.size.toFloat()
            val barWidth = (slotWidth * 0.34f).coerceIn(3.5f, 16f)
            val anim = progress.value

            points.forEachIndexed { idx, pt ->
                val centerX = idx * slotWidth + slotWidth / 2f
                val isSelected = selectedIndex == idx
                if (isSelected) {
                    drawRoundRect(
                        color = highlightBg,
                        topLeft = Offset(idx * slotWidth + 1f, 4f),
                        size = Size((slotWidth - 2f).coerceAtLeast(4f), chartBottom - 4f),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                }
                val dimAlpha = if (selectedIndex != null && !isSelected) 0.38f else 1f
                if (pt.expenseCents > 0) {
                    val bh = (pt.expenseCents.toFloat() / maxVal) * chartHeight * anim
                    drawRoundRect(
                        color = ledgerColors.expense.copy(alpha = dimAlpha),
                        topLeft = Offset(centerX - barWidth - 1f, chartBottom - bh),
                        size = Size(barWidth, bh.coerceAtLeast(3f)),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                }
                if (pt.incomeCents > 0) {
                    val bh = (pt.incomeCents.toFloat() / maxVal) * chartHeight * anim
                    drawRoundRect(
                        color = ledgerColors.income.copy(alpha = dimAlpha),
                        topLeft = Offset(centerX + 1f, chartBottom - bh),
                        size = Size(barWidth, bh.coerceAtLeast(3f)),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val firstDay = points.firstOrNull()?.day ?: 1
            val midDay = points.getOrNull(points.size / 2)?.day ?: 15
            val lastDay = points.lastOrNull()?.day ?: 30
            Text("${firstDay}日", style = MaterialTheme.typography.labelSmall, color = labelColor)
            Text("${midDay}日", style = MaterialTheme.typography.labelSmall, color = labelColor)
            Text("${lastDay}日", style = MaterialTheme.typography.labelSmall, color = labelColor)
        }
    }
}

@Composable
fun CategoryDonutChart(
    slices: List<CategorySlice>,
    totalCents: Long,
    currencySymbol: String,
    centerLabel: String,
    selectedCategoryId: String? = null,
    onSelectCategory: ((String?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val progress = remember { Animatable(0f) }
    LaunchedEffect(slices, totalCents) {
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(460, easing = FastOutSlowInEasing))
    }

    val selectedSlice = remember(slices, selectedCategoryId) {
        selectedCategoryId?.let { id -> slices.firstOrNull { it.categoryId == id } }
    }

    Box(
        modifier = modifier.size(188.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(slices, selectedCategoryId) {
                    if (onSelectCategory == null || slices.isEmpty()) return@pointerInput
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val dist = hypot(dx, dy)
                        val minDim = minOf(size.width, size.height).toFloat()
                        val minR = minDim * 0.22f
                        val maxR = minDim * 0.50f
                        if (dist < minR || dist > maxR) {
                            onSelectCategory(null)
                            return@detectTapGestures
                        }
                        var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                        if (angle < 0f) angle += 360f
                        var acc = 0f
                        for (s in slices) {
                            val span = s.percentage * 360f
                            if (angle >= acc && angle <= acc + span) {
                                onSelectCategory(if (selectedCategoryId == s.categoryId) null else s.categoryId)
                                return@detectTapGestures
                            }
                            acc += span
                        }
                    }
                },
        ) {
            val baseStroke = 28.dp.toPx()
            val inset = (baseStroke + 6.dp.toPx()) / 2f
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            if (slices.isEmpty() || totalCents <= 0L) {
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = baseStroke),
                )
                return@Canvas
            }

            val anim = progress.value
            var startAngle = -90f
            val gap = if (slices.size > 1) 2.5f else 0f
            slices.forEach { slice ->
                val isSelected = selectedCategoryId == slice.categoryId
                val sliceAlpha = if (selectedCategoryId != null && !isSelected) 0.35f else 1f
                val strokeW = if (isSelected) baseStroke + 5.dp.toPx() else baseStroke
                val fullSpan = slice.percentage * 360f
                val sweep = ((fullSpan - gap) * anim).coerceAtLeast(1.2f)
                drawArc(
                    color = slice.color.copy(alpha = sliceAlpha),
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Butt),
                )
                startAngle += fullSpan * anim
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 28.dp),
        ) {
            if (selectedSlice != null) {
                Text(
                    text = "${selectedSlice.name} · ${(selectedSlice.percentage * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = selectedSlice.color,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = MoneyUtil.formatCents(selectedSlice.amountCents, currencySymbol),
                    style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Text(
                    text = centerLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = MoneyUtil.formatCents(totalCents, currencySymbol),
                    style = MoneyBodyTextStyle.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
fun MonthlyTrendChart(
    points: List<MonthlyCyclePoint>,
    currencySymbol: String = "¥",
    modifier: Modifier = Modifier,
) {
    val ledgerColors = LocalLedgerColors.current
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    var selectedIdx by remember(points) { mutableStateOf<Int?>(null) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(points) {
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val selected = selectedIdx?.let { points.getOrNull(it) }
            AnimatedVisibility(visible = selected != null, enter = fadeIn(), exit = fadeOut()) {
                if (selected != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = "${selected.periodLabel} · 净支 ${MoneyUtil.formatCents(selected.expenseCents, currencySymbol)} / 收 ${MoneyUtil.formatCents(selected.incomeCents, currencySymbol)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            if (selected == null) {
                Text(
                    text = "点击月份查看对比详情",
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColor.copy(alpha = 0.75f),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                LegendDot(color = ledgerColors.expense, label = "净支出")
                Spacer(modifier = Modifier.width(12.dp))
                LegendDot(color = ledgerColors.income, label = "收入")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(154.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.isEmpty() || size.width <= 0) return@detectTapGestures
                        val slot = size.width.toFloat() / points.size.toFloat()
                        val idx = (offset.x / slot).toInt().coerceIn(0, points.lastIndex)
                        selectedIdx = if (selectedIdx == idx) null else idx
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val chartBottom = h - 14f
            val chartHeight = (chartBottom - 8f).coerceAtLeast(10f)
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)

            drawLine(gridColor, Offset(0f, chartBottom), Offset(w, chartBottom), strokeWidth = 2f)
            drawLine(
                color = gridColor,
                start = Offset(0f, chartBottom - chartHeight / 2f),
                end = Offset(w, chartBottom - chartHeight / 2f),
                strokeWidth = 1.2f,
                pathEffect = dash,
            )

            if (points.isEmpty()) return@Canvas
            val maxVal = points.maxOf { maxOf(it.expenseCents, it.incomeCents) }.coerceAtLeast(100L)
            val slotWidth = w / points.size.toFloat()
            val barWidth = (slotWidth * 0.28f).coerceIn(8f, 24f)
            val anim = progress.value

            points.forEachIndexed { idx, pt ->
                val centerX = idx * slotWidth + slotWidth / 2f
                val isSelected = selectedIdx == idx
                if (isSelected) {
                    drawRoundRect(
                        color = highlightBg,
                        topLeft = Offset(idx * slotWidth + 4f, 4f),
                        size = Size((slotWidth - 8f).coerceAtLeast(8f), chartBottom - 4f),
                        cornerRadius = CornerRadius(10f, 10f),
                    )
                }
                val dimAlpha = if (selectedIdx != null && !isSelected) 0.38f else 1f
                if (pt.expenseCents > 0) {
                    val bh = (pt.expenseCents.toFloat() / maxVal) * chartHeight * anim
                    drawRoundRect(
                        color = ledgerColors.expense.copy(alpha = dimAlpha),
                        topLeft = Offset(centerX - barWidth - 2f, chartBottom - bh),
                        size = Size(barWidth, bh.coerceAtLeast(4f)),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                }
                if (pt.incomeCents > 0) {
                    val bh = (pt.incomeCents.toFloat() / maxVal) * chartHeight * anim
                    drawRoundRect(
                        color = ledgerColors.income.copy(alpha = dimAlpha),
                        topLeft = Offset(centerX + 2f, chartBottom - bh),
                        size = Size(barWidth, bh.coerceAtLeast(4f)),
                        cornerRadius = CornerRadius(6f, 6f),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            points.forEachIndexed { idx, pt ->
                val isSelected = selectedIdx == idx
                Text(
                    text = pt.periodLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else labelColor,
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(8.dp)) {
            drawCircle(color = color)
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
