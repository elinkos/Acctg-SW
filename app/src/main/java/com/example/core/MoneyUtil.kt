package com.example.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Integer-cent currency arithmetic & formatting. Zero floating-point drift.
 */
object MoneyUtil {
    private val currencySymbols = DecimalFormatSymbols(Locale.US)
    private val groupingFormatTl: ThreadLocal<DecimalFormat> = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat = DecimalFormat("#,##0", currencySymbols)
    }

    fun formatCents(
        cents: Long,
        symbol: String = "¥",
        showPositiveSign: Boolean = false,
        withGrouping: Boolean = true,
    ): String {
        val negative = cents < 0
        val absCents = kotlin.math.abs(cents)
        val yuan = absCents / 100
        val fen = absCents % 100
        val yuanStr = if (withGrouping) {
            groupingFormatTl.get()!!.format(yuan)
        } else {
            yuan.toString()
        }
        val sign = when {
            negative -> "-"
            showPositiveSign && cents > 0 -> "+"
            else -> ""
        }
        return "$sign$symbol$yuanStr.${fen.toString().padStart(2, '0')}"
    }

    fun centsToPlainYuan(cents: Long): String {
        val negative = cents < 0
        val absCents = kotlin.math.abs(cents)
        val yuan = absCents / 100
        val fen = absCents % 100
        val prefix = if (negative) "-" else ""
        return "$prefix$yuan.${fen.toString().padStart(2, '0')}"
    }

    fun yuanStringToCents(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
            .replace(",", "")
            .replace("¥", "")
            .replace("￥", "")
            .replace("元", "")
        return runCatching {
            BigDecimal(cleaned)
                .multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        }.getOrNull()
    }

    /**
     * Evaluates simple calculator expressions like "12.50+8.3-2" into exact integer cents.
     * Supports '+' and '-' operators cleanly without floating-point errors.
     */
    fun evaluateExpressionToCents(expression: String): Long? {
        val trimmed = expression.trim().replace(" ", "")
        if (trimmed.isEmpty()) return null

        var total = BigDecimal.ZERO
        var currentSign = 1
        val token = StringBuilder()

        fun flushToken(): Boolean {
            if (token.isEmpty()) return true
            val parsed = runCatching { BigDecimal(token.toString()) }.getOrNull() ?: return false
            total = if (currentSign >= 0) total.add(parsed) else total.subtract(parsed)
            token.clear()
            return true
        }

        for (i in trimmed.indices) {
            val ch = trimmed[i]
            when {
                ch == '+' -> {
                    if (!flushToken()) return null
                    currentSign = 1
                }
                ch == '-' -> {
                    if (token.isEmpty() && i == 0) {
                        currentSign = -1
                    } else {
                        if (!flushToken()) return null
                        currentSign = -1
                    }
                }
                ch.isDigit() || ch == '.' -> token.append(ch)
                else -> return null
            }
        }
        if (!flushToken()) return null

        return runCatching {
            total.multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        }.getOrNull()
    }
}
