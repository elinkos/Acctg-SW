package com.example.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "accounts",
    indices = [Index(value = ["deleted_at", "sort_order"])],
)
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // AccountType
    @ColumnInfo(name = "initial_balance") val initialBalance: Long,
    val currency: String = "CNY",
    @ColumnInfo(name = "include_in_assets") val includeInAssets: Boolean = true,
    val archived: Boolean = false,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "billing_day") val billingDay: Int? = null,
    @ColumnInfo(name = "repayment_day") val repaymentDay: Int? = null,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "categories",
    indices = [Index(value = ["deleted_at", "type", "sort_order"]), Index(value = ["parent_id"])],
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "parent_id") val parentId: String? = null,
    val type: String, // expense / income
    val icon: String,
    val color: String, // #RRGGBB
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["deleted_at"])],
)
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["occurred_at"]),
        Index(value = ["account_id"]),
        Index(value = ["to_account_id"]),
        Index(value = ["category_id"]),
        Index(value = ["deleted_at", "occurred_at"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val type: String, // TxType: expense / income / transfer
    val amount: Long, // positive integer cents
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "to_account_id") val toAccountId: String? = null,
    @ColumnInfo(name = "category_id") val categoryId: String? = null,
    @ColumnInfo(name = "occurred_at") val occurredAt: String, // UTC ISO-8601
    val merchant: String? = null,
    val note: String? = null,
    val source: String = TxSource.MANUAL,
    @ColumnInfo(name = "payment_channel") val paymentChannel: String? = null,
    @ColumnInfo(name = "candidate_id") val candidateId: String? = null,
    @ColumnInfo(name = "refunded_tx_id") val refundedTxId: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "transaction_tags",
    primaryKeys = ["transaction_id", "tag_id"],
    indices = [Index(value = ["tag_id"]), Index(value = ["deleted_at"])],
)
data class TransactionTagEntity(
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    @ColumnInfo(name = "tag_id") val tagId: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "attachments",
    indices = [Index(value = ["transaction_id"]), Index(value = ["deleted_at"])],
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "transaction_id") val transactionId: String,
    @ColumnInfo(name = "local_path") val localPath: String,
    val mime: String,
    val size: Long,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "budgets",
    indices = [Index(value = ["period", "category_id", "deleted_at"])],
)
data class BudgetEntity(
    @PrimaryKey val id: String,
    val period: String, // yyyy-MM
    @ColumnInfo(name = "category_id") val categoryId: String? = null, // null = monthly total budget
    val amount: Long,
    @ColumnInfo(name = "start_day") val startDay: Int = 1,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "recurring_bills",
    indices = [Index(value = ["deleted_at", "enabled", "next_due_at"])],
)
data class RecurringBillEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // expense / income / transfer
    val amount: Long,
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "to_account_id") val toAccountId: String? = null,
    @ColumnInfo(name = "category_id") val categoryId: String? = null,
    val rule: String, // RecurringRuleType
    @ColumnInfo(name = "interval_days") val intervalDays: Int = 1,
    @ColumnInfo(name = "next_due_at") val nextDueAt: String, // UTC ISO-8601
    @ColumnInfo(name = "remind_days") val remindDays: Int = 1,
    val enabled: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "candidate_bills",
    indices = [
        Index(value = ["deleted_at", "status", "created_at"]),
        Index(value = ["source", "parsed_amount", "parsed_time"]),
    ],
)
data class CandidateBillEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "raw_text") val rawText: String,
    val source: String, // notification / sms / share_text
    @ColumnInfo(name = "source_package") val sourcePackage: String? = null,
    @ColumnInfo(name = "parsed_type") val parsedType: String = TxType.EXPENSE,
    @ColumnInfo(name = "parsed_amount") val parsedAmount: Long? = null,
    @ColumnInfo(name = "parsed_merchant") val parsedMerchant: String? = null,
    @ColumnInfo(name = "parsed_account_hint") val parsedAccountHint: String? = null,
    @ColumnInfo(name = "payment_channel") val paymentChannel: String? = null,
    @ColumnInfo(name = "parsed_time") val parsedTime: String,
    val confidence: Float = 0f,
    val status: String = CandidateStatus.PENDING, // CandidateStatus
    @ColumnInfo(name = "transaction_id") val transactionId: String? = null,
    @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "fail_reason") val failReason: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "merchant_rules",
    indices = [Index(value = ["merchant_key", "deleted_at"])],
)
data class MerchantRuleEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "merchant_key") val merchantKey: String,
    @ColumnInfo(name = "category_id") val categoryId: String? = null,
    @ColumnInfo(name = "account_id") val accountId: String? = null,
    @ColumnInfo(name = "hit_count") val hitCount: Int = 1,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "sync_ops",
    indices = [Index(value = ["lamport"]), Index(value = ["entity", "entity_id"])],
)
data class SyncOpEntity(
    @PrimaryKey @ColumnInfo(name = "op_id") val opId: String,
    val entity: String,
    @ColumnInfo(name = "entity_id") val entityId: String,
    @ColumnInfo(name = "op_type") val opType: String, // upsert / delete
    val payload: String,
    val lamport: Long,
    @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "created_at") val createdAt: String,
)

@Entity(tableName = "app_meta")
data class AppMetaEntity(
    @PrimaryKey val id: Int = 1,
    @ColumnInfo(name = "schema_version") val schemaVersion: Int = 1,
    @ColumnInfo(name = "protocol_version") val protocolVersion: Int = 1,
    @ColumnInfo(name = "device_id") val deviceId: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
)

@Entity(
    tableName = "quick_templates",
    indices = [Index(value = ["deleted_at", "sort_order"])],
)
data class QuickTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // expense / income / transfer
    val amount: Long, // integer cents
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "to_account_id") val toAccountId: String? = null,
    @ColumnInfo(name = "category_id") val categoryId: String? = null,
    val merchant: String? = null,
    val note: String? = null,
    @ColumnInfo(name = "use_count") val useCount: Int = 0,
    @ColumnInfo(name = "sort_order") val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)

@Entity(
    tableName = "savings_goals",
    indices = [Index(value = ["deleted_at", "completed"])],
)
data class SavingsGoalEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "target_amount") val targetAmount: Long, // integer cents
    @ColumnInfo(name = "saved_amount") val savedAmount: Long = 0L,
    @ColumnInfo(name = "account_id") val accountId: String? = null,
    @ColumnInfo(name = "deadline_utc") val deadlineUtc: String? = null,
    val color: String = "#1B5E4A",
    val completed: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: String,
    @ColumnInfo(name = "updated_at") val updatedAt: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: String? = null,
)
