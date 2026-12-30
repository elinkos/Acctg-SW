package com.example.autocapture

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

data class ParsingRule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val packageHints: List<String> = emptyList(),
    val keywordHints: List<String> = emptyList(),
    val excludeKeywords: List<String> = emptyList(),
    val amountRegex: String,
    val merchantRegex: String? = null,
    val defaultAccountHint: String? = null,
    val txType: String = "expense", // expense / income / auto
    val baseConfidence: Float = 0.85f,
)

data class ParsingRuleSet(
    val version: Int = 1,
    val rules: List<ParsingRule>,
)

object DefaultParsingRules {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val adapter = moshi.adapter(ParsingRuleSet::class.java).indent("  ")

    val defaultRuleSet = ParsingRuleSet(
        version = 1,
        rules = listOf(
            ParsingRule(
                id = "wechat_pay_expense",
                name = "微信支付支出",
                packageHints = listOf("com.tencent.mm"),
                keywordHints = listOf("付款", "消费", "支出", "扣款", "向"),
                excludeKeywords = listOf("验证码", "登录", "撤回", "发来一条消息", "收款", "到账", "退款"),
                amountRegex = """(?:付款|支付|消费|支出|扣款|¥|￥)\s*([0-9]+(?:\.[0-9]{1,2})?)元?""",
                merchantRegex = """(?:收款方|向|商户|门店)[：:\s]*([^\s，,。；;]{2,24})""",
                defaultAccountHint = "微信钱包",
                txType = "expense",
                baseConfidence = 0.92f,
            ),
            ParsingRule(
                id = "wechat_pay_income",
                name = "微信收款/转账",
                packageHints = listOf("com.tencent.mm"),
                keywordHints = listOf("微信收款", "已收款", "转入", "退款到账", "收款到账", "收到"),
                excludeKeywords = listOf("验证码"),
                amountRegex = """(?:收款|到账|转入|收到[^\d]{0,8}|¥|￥)\s*([0-9]+(?:\.[0-9]{1,2})?)元?""",
                merchantRegex = """(?:来自|付款方|商户)[：:\s]*([^\s，,。；;]{2,24})""",
                defaultAccountHint = "微信钱包",
                txType = "income",
                baseConfidence = 0.90f,
            ),
            ParsingRule(
                id = "alipay_expense",
                name = "支付宝支出",
                packageHints = listOf("com.eg.android.AlipayGphone"),
                keywordHints = listOf("成功付款", "付款", "花呗", "扣款", "消费", "支出"),
                excludeKeywords = listOf("验证码", "蚂蚁森林", "庄园", "收到", "收款", "到账", "转入"),
                amountRegex = """(?:付款|支付|消费|扣款|¥|￥)\s*([0-9]+(?:\.[0-9]{1,2})?)元?""",
                merchantRegex = """(?:向|在|商户|商家)[：:\s]*([^\s，,。；;]{2,24})""",
                defaultAccountHint = "支付宝",
                txType = "expense",
                baseConfidence = 0.92f,
            ),
            ParsingRule(
                id = "alipay_income",
                name = "支付宝收款/转入",
                packageHints = listOf("com.eg.android.AlipayGphone"),
                keywordHints = listOf("收到", "收款", "已转入", "到账", "余额宝收益"),
                excludeKeywords = listOf("验证码"),
                amountRegex = """(?:收到[^\d]{0,8}|转入[^\d]{0,8}|到账|收款|¥|￥)\s*([0-9]+(?:\.[0-9]{1,2})?)元?""",
                merchantRegex = """(?:来自|付款方)[：:\s]*([^\s，,。；;]{2,24})""",
                defaultAccountHint = "支付宝",
                txType = "income",
                baseConfidence = 0.90f,
            ),
            ParsingRule(
                id = "bank_card_expense",
                name = "银行卡/信用卡消费",
                packageHints = listOf("com.icbc", "cmb.pb", "com.chinamworld.main", "com.android.bankabc", "com.boc", "com.unionpay"),
                keywordHints = listOf("尾号", "消费", "支出", "扣款", "快捷支付", "刷卡", "网上支付"),
                excludeKeywords = listOf("验证码", "动态码", "校验码", "余额不足提醒"),
                amountRegex = """(?:支出|消费|扣款|人民币|RMB|CNY|¥|￥)\s*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)\s*元?""",
                merchantRegex = """(?:商户|在|消费[于在]?)[：:\s]*([^\s，,。；;]{2,24})""",
                defaultAccountHint = "储蓄卡",
                txType = "expense",
                baseConfidence = 0.88f,
            ),
            ParsingRule(
                id = "bank_card_income",
                name = "银行卡入账/工资",
                packageHints = listOf("com.icbc", "cmb.pb", "com.chinamworld.main", "com.android.bankabc", "com.boc"),
                keywordHints = listOf("收入", "入账", "工资", "代发", "转入", "退款"),
                excludeKeywords = listOf("验证码", "动态码"),
                amountRegex = """(?:收入|入账|转入|代发|人民币|RMB|CNY|¥|￥)\s*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)\s*元?""",
                merchantRegex = """(?:摘要|附言|来源|对方)[：:\s]*([^\s，,。；;]{2,24})""",
                defaultAccountHint = "储蓄卡",
                txType = "income",
                baseConfidence = 0.86f,
            ),
            ParsingRule(
                id = "generic_payment_text",
                name = "通用账单文本解析",
                packageHints = emptyList(),
                keywordHints = listOf("付款", "消费", "支出", "支付", "收款", "入账", "扣款", "转账"),
                excludeKeywords = listOf("验证码", "动态口令"),
                amountRegex = """(?:¥|￥|RMB|CNY|金额[：:\s]?|支出|消费|付款|支付|收款|入账)\s*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)\s*元?""",
                merchantRegex = """(?:商户|商家|向|收款方|交易对方)[：:\s]*([^\s，,。；;]{2,24})""",
                defaultAccountHint = null,
                txType = "auto",
                baseConfidence = 0.72f,
            ),
        ),
    )

    fun toJson(ruleSet: ParsingRuleSet): String = adapter.toJson(ruleSet)

    fun fromJson(json: String?): ParsingRuleSet {
        if (json.isNullOrBlank()) return defaultRuleSet
        return runCatching { adapter.fromJson(json) }.getOrNull() ?: defaultRuleSet
    }
}
