package com.example.data.backup

import com.example.data.db.AccountEntity
import com.example.data.db.AttachmentEntity
import com.example.data.db.BudgetEntity
import com.example.data.db.CandidateBillEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.MerchantRuleEntity
import com.example.data.db.QuickTemplateEntity
import com.example.data.db.RecurringBillEntity
import com.example.data.db.SavingsGoalEntity
import com.example.data.db.SyncOpEntity
import com.example.data.db.TagEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionTagEntity

data class LedgerBackupEnvelope(
    val schema_version: Int,
    val protocol_version: Int,
    val device_id: String,
    val exported_at: String,
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val transaction_tags: List<TransactionTagEntity> = emptyList(),
    val attachments: List<AttachmentEntity> = emptyList(),
    val budgets: List<BudgetEntity> = emptyList(),
    val recurring_bills: List<RecurringBillEntity> = emptyList(),
    val candidate_bills: List<CandidateBillEntity> = emptyList(),
    val merchant_rules: List<MerchantRuleEntity> = emptyList(),
    val quick_templates: List<QuickTemplateEntity> = emptyList(),
    val savings_goals: List<SavingsGoalEntity> = emptyList(),
    val sync_ops: List<SyncOpEntity> = emptyList(),
)

enum class ImportConflictMode {
    MERGE,
    OVERWRITE,
}

data class JsonImportPreview(
    val schemaVersion: Int,
    val protocolVersion: Int,
    val deviceId: String,
    val exportedAt: String,
    val accountCount: Int,
    val categoryCount: Int,
    val transactionCount: Int,
    val budgetCount: Int,
    val recurringCount: Int,
    val envelope: LedgerBackupEnvelope,
    val attachmentFileCount: Int = 0,
)

enum class CsvTemplateType(val label: String) {
    STANDARD("标准模板 (青禾记账)"),
    WECHAT("微信账单 CSV"),
    ALIPAY("支付宝账单 CSV"),
}

data class ParsedCsvRow(
    val rowNumber: Int,
    val type: String,
    val amountCents: Long,
    val accountName: String,
    val toAccountName: String?,
    val categoryName: String?,
    val occurredAtUtc: String,
    val merchant: String?,
    val tags: List<String>,
    val note: String?,
    val paymentChannel: String? = null,
)

data class CsvRowError(
    val rowNumber: Int,
    val reason: String,
    val rawLine: String,
)

data class CsvImportPreview(
    val template: CsvTemplateType,
    val totalRows: Int,
    val validRows: List<ParsedCsvRow>,
    val errors: List<CsvRowError>,
    val skippedCount: Int = 0,
)

data class CsvImportResult(
    val importedCount: Int,
    val skippedDuplicateCount: Int,
)
