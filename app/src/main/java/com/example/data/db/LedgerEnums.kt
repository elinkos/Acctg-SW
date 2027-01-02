package com.example.data.db

object TxType {
    const val EXPENSE = "expense"
    const val INCOME = "income"
    const val TRANSFER = "transfer"
    const val REFUND = "refund"
}

object AccountType {
    const val CASH = "cash"
    const val DEBIT_CARD = "debit_card"
    const val CREDIT_CARD = "credit_card"
    const val EWALLET = "ewallet"
    const val OTHER = "other"

    fun displayName(type: String): String = when (type) {
        CASH -> "现金"
        DEBIT_CARD -> "储蓄卡"
        CREDIT_CARD -> "信用卡"
        EWALLET -> "电子钱包"
        else -> "其他账户"
    }
}

object TxSource {
    const val MANUAL = "manual"
    const val NOTIFICATION = "notification"
    const val SMS = "sms"
    const val SHARE_TEXT = "share_text"
    const val RECURRING = "recurring"
    const val IMPORT_JSON = "import_json"
    const val IMPORT_CSV = "import_csv"

    fun displayName(source: String): String = when (source) {
        MANUAL -> "手动记账"
        NOTIFICATION -> "通知监听"
        SMS -> "短信解析"
        SHARE_TEXT -> "文本解析"
        RECURRING -> "周期入账"
        IMPORT_JSON -> "JSON恢复"
        IMPORT_CSV -> "CSV导入"
        else -> source
    }
}

object CandidateStatus {
    const val PENDING = "pending"
    const val CONFIRMED = "confirmed"
    const val IGNORED = "ignored"
    const val FAILED = "failed"

    fun displayName(status: String): String = when (status) {
        PENDING -> "待确认"
        CONFIRMED -> "已入账"
        IGNORED -> "已忽略"
        FAILED -> "解析失败"
        else -> status
    }
}

object RecurringRuleType {
    const val DAILY = "daily"
    const val WEEKLY = "weekly"
    const val MONTHLY = "monthly"
    const val YEARLY = "yearly"
    const val CUSTOM_DAYS = "custom_days"

    fun displayName(rule: String, intervalDays: Int = 1): String = when (rule) {
        DAILY -> "每天"
        WEEKLY -> "每周"
        MONTHLY -> "每月"
        YEARLY -> "每年"
        CUSTOM_DAYS -> "每${intervalDays}天"
        else -> "每月"
    }
}

/**
 * Pass-through payment rail / method (distinct from the funding Account / Balance Sheet subject).
 * Example: WeChat Pay bound to a CMB bank card -> account = CMB Card, paymentChannel = WECHAT_PAY.
 */
object PaymentChannel {
    const val WECHAT_PAY = "wechat_pay"
    const val ALIPAY = "alipay"
    const val UNIONPAY = "unionpay"
    const val BANK_DIRECT = "bank_direct"
    const val CASH = "cash"
    const val AUTO_DEBIT = "auto_debit"
    const val OTHER = "other"

    val selectableValues: List<String> = listOf(
        WECHAT_PAY,
        ALIPAY,
        UNIONPAY,
        BANK_DIRECT,
        CASH,
        AUTO_DEBIT,
        OTHER,
    )

    fun displayName(channel: String?): String = when (channel) {
        WECHAT_PAY -> "微信支付"
        ALIPAY -> "支付宝"
        UNIONPAY -> "云闪付"
        BANK_DIRECT -> "银行直付"
        CASH -> "现金"
        AUTO_DEBIT -> "自动扣款"
        OTHER -> "其他"
        else -> "未指定"
    }

    fun inferFromTextOrPackage(text: String, packageName: String? = null): String? = when {
        packageName == "com.tencent.mm" || text.contains("微信") -> WECHAT_PAY
        packageName == "com.eg.android.AlipayGphone" || text.contains("支付宝") || text.contains("花呗") -> ALIPAY
        packageName == "com.unionpay" || text.contains("云闪付") -> UNIONPAY
        packageName in setOf("com.icbc", "cmb.pb", "com.chinamworld.main", "com.android.bankabc", "com.boc") ||
            text.contains("尾号") || text.contains("刷卡") || text.contains("银行") -> BANK_DIRECT
        text.contains("自动扣款") || text.contains("代扣") -> AUTO_DEBIT
        else -> null
    }
}
