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
