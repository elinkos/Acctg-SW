package com.example.autocapture

import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.UuidV7
import com.example.data.db.CandidateBillEntity
import com.example.data.db.CandidateStatus
import com.example.data.db.PaymentChannel
import com.example.data.db.TxType
import java.util.concurrent.ConcurrentHashMap

sealed interface ParseOutcome {
    data object Irrelevant : ParseOutcome
    data class Parsed(
        val ruleId: String,
        val ruleName: String,
        val txType: String,
        val amountCents: Long,
        val merchant: String?,
        val accountHint: String?,
        val paymentChannel: String? = null,
        val confidence: Float,
    ) : ParseOutcome

    data class Failed(
        val reason: String,
        val accountHint: String?,
    ) : ParseOutcome
}

object BillParserEngine {
    private val knownPaymentPackages = setOf(
        "com.tencent.mm",
        "com.eg.android.AlipayGphone",
        "com.unionpay",
        "com.icbc",
        "cmb.pb",
        "com.chinamworld.main",
        "com.android.bankabc",
        "com.boc",
        "com.sankuai.meituan",
        "com.jingdong.app.mall",
    )

    private val incomeKeywords = listOf("收款", "入账", "到账", "收入", "转入", "退款", "工资", "代发", "收到")
    private val expenseKeywords = listOf("付款", "消费", "支出", "支付", "扣款", "刷卡", "花呗")
    private val verificationCodeKeywords = listOf("验证码", "动态码", "校验码", "短信验证", "OTP")
    private val fallbackYuanRegex = Regex("""([0-9]+(?:\.[0-9]{1,2})?)\s*元""")
    private val regexCache = ConcurrentHashMap<String, Regex>()

    private fun compiledRegex(pattern: String, ignoreCase: Boolean): Regex? {
        val cacheKey = "${if (ignoreCase) "i" else "s"}:$pattern"
        regexCache[cacheKey]?.let { return it }
        val compiled = runCatching {
            if (ignoreCase) Regex(pattern, RegexOption.IGNORE_CASE) else Regex(pattern)
        }.getOrNull() ?: return null
        if (regexCache.size < 128) {
            regexCache[cacheKey] = compiled
        }
        return compiled
    }

    fun parse(
        rawText: String,
        packageName: String? = null,
        ruleSet: ParsingRuleSet = DefaultParsingRules.defaultRuleSet,
    ): ParseOutcome {
        val text = rawText.trim()
        if (text.isBlank()) return ParseOutcome.Irrelevant
        if (verificationCodeKeywords.any { text.contains(it, ignoreCase = true) }) {
            return ParseOutcome.Irrelevant
        }

        val enabledRules = ruleSet.rules.filter { it.enabled }
        // Prioritize rules matching packageHints first, then generic rules
        val prioritized = enabledRules.sortedByDescending { rule ->
            when {
                packageName != null && rule.packageHints.any { packageName.contains(it, ignoreCase = true) } -> 2
                rule.packageHints.isEmpty() -> 1
                else -> 0
            }
        }

        for (rule in prioritized) {
            if (rule.packageHints.isNotEmpty() && packageName != null &&
                rule.packageHints.none { packageName.contains(it, ignoreCase = true) }
            ) {
                continue
            }
            if (rule.excludeKeywords.any { text.contains(it, ignoreCase = true) }) {
                continue
            }
            if (rule.keywordHints.isNotEmpty() && rule.keywordHints.none { text.contains(it, ignoreCase = true) }) {
                continue
            }

            val amountRegex = compiledRegex(rule.amountRegex, ignoreCase = true) ?: continue
            val match = amountRegex.find(text)
            if (match != null) {
                val amountStr = match.groupValues.getOrNull(1)
                val cents = MoneyUtil.yuanStringToCents(amountStr)
                if (cents != null && cents > 0) {
                    val merchant = rule.merchantRegex?.let { mr ->
                        compiledRegex(mr, ignoreCase = false)?.find(text)?.groupValues?.getOrNull(1)?.trim()
                    }?.takeIf { it.isNotBlank() }

                    val txType = when (rule.txType) {
                        "auto" -> detectTxType(text)
                        else -> rule.txType
                    }

                    val accountHint = detectAccountHint(text, packageName) ?: rule.defaultAccountHint
                    val paymentChannel = PaymentChannel.inferFromTextOrPackage(text, packageName)
                    val confidence = (rule.baseConfidence + if (merchant != null) 0.05f else 0f).coerceAtMost(0.99f)

                    return ParseOutcome.Parsed(
                        ruleId = rule.id,
                        ruleName = rule.name,
                        txType = txType,
                        amountCents = cents,
                        merchant = merchant,
                        accountHint = accountHint,
                        paymentChannel = paymentChannel,
                        confidence = confidence,
                    )
                }
            }
        }

        // Fallback number extraction if it looks like a payment message
        val looksLikePayment = (packageName != null && knownPaymentPackages.any { packageName.contains(it) }) ||
            (expenseKeywords + incomeKeywords).any { text.contains(it) }

        if (!looksLikePayment) {
            return ParseOutcome.Irrelevant
        }

        val fallbackAmount = fallbackYuanRegex.find(text)
            ?.groupValues?.getOrNull(1)
            ?.let { MoneyUtil.yuanStringToCents(it) }

        if (fallbackAmount != null && fallbackAmount > 0) {
            return ParseOutcome.Parsed(
                ruleId = "fallback_yuan",
                ruleName = "兜底金额识别",
                txType = detectTxType(text),
                amountCents = fallbackAmount,
                merchant = null,
                accountHint = detectAccountHint(text, packageName),
                paymentChannel = PaymentChannel.inferFromTextOrPackage(text, packageName),
                confidence = 0.55f,
            )
        }

        return ParseOutcome.Failed(
            reason = "检测到疑似账单消息，但未能提取有效金额",
            accountHint = detectAccountHint(text, packageName),
        )
    }

    private fun detectTxType(text: String): String {
        val cleaned = text.replace("支付宝", "").replace("微信支付", "")
        val hasIncome = incomeKeywords.any { cleaned.contains(it) }
        val hasExpense = expenseKeywords.any { cleaned.contains(it) }
        return when {
            hasIncome && !hasExpense -> TxType.INCOME
            else -> TxType.EXPENSE
        }
    }

    private fun detectAccountHint(text: String, packageName: String?): String? = when {
        text.contains("微信") || packageName == "com.tencent.mm" -> "微信钱包"
        text.contains("花呗") || text.contains("信用卡") -> "信用卡"
        text.contains("支付宝") || packageName == "com.eg.android.AlipayGphone" -> "支付宝"
        text.contains("尾号") || text.contains("银行") || text.contains("储蓄卡") -> "储蓄卡"
        else -> null
    }

    fun buildCandidateEntity(
        rawText: String,
        source: String,
        packageName: String?,
        deviceId: String,
        outcome: ParseOutcome,
        timestampMillis: Long = System.currentTimeMillis(),
    ): CandidateBillEntity? {
        val nowIso = DateTimeUtil.formatUtcIso(timestampMillis)
        return when (outcome) {
            is ParseOutcome.Irrelevant -> null
            is ParseOutcome.Parsed -> CandidateBillEntity(
                id = UuidV7.generate(timestampMillis),
                rawText = rawText,
                source = source,
                sourcePackage = packageName,
                parsedType = outcome.txType,
                parsedAmount = outcome.amountCents,
                parsedMerchant = outcome.merchant,
                parsedAccountHint = outcome.accountHint,
                paymentChannel = outcome.paymentChannel,
                parsedTime = nowIso,
                confidence = outcome.confidence,
                status = CandidateStatus.PENDING,
                deviceId = deviceId,
                createdAt = nowIso,
                updatedAt = nowIso,
            )
            is ParseOutcome.Failed -> CandidateBillEntity(
                id = UuidV7.generate(timestampMillis),
                rawText = rawText,
                source = source,
                sourcePackage = packageName,
                parsedType = TxType.EXPENSE,
                parsedAmount = null,
                parsedMerchant = null,
                parsedAccountHint = outcome.accountHint,
                parsedTime = nowIso,
                confidence = 0.1f,
                status = CandidateStatus.FAILED,
                failReason = outcome.reason,
                deviceId = deviceId,
                createdAt = nowIso,
                updatedAt = nowIso,
            )
        }
    }
}
