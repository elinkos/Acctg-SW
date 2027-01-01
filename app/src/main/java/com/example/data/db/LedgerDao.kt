package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class AccountDeltaProjection(
    val accountId: String,
    val netDelta: Long,
)

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts WHERE deleted_at IS NULL ORDER BY archived ASC, sort_order ASC, created_at ASC")
    fun observeActive(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY sort_order ASC")
    suspend fun getAllIncludingDeleted(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(accounts: List<AccountEntity>)

    @Query("DELETE FROM accounts")
    suspend fun hardDeleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE deleted_at IS NULL ORDER BY sort_order ASC, created_at ASC")
    fun observeActive(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sort_order ASC")
    suspend fun getAllIncludingDeleted(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CategoryEntity?

    @Query("SELECT COUNT(*) FROM transactions WHERE deleted_at IS NULL AND category_id = :categoryId")
    suspend fun countTransactionsUsingCategory(categoryId: String): Int

    @Query("SELECT COUNT(*) FROM categories WHERE deleted_at IS NULL AND parent_id = :parentId")
    suspend fun countSubcategories(parentId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories")
    suspend fun hardDeleteAll()
}

@Dao
interface TagDao {
    @Query("SELECT * FROM tags WHERE deleted_at IS NULL ORDER BY created_at ASC")
    fun observeActive(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags ORDER BY created_at ASC")
    suspend fun getAllIncludingDeleted(): List<TagEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tag: TagEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tags: List<TagEntity>)

    @Query("DELETE FROM tags")
    suspend fun hardDeleteAll()
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deleted_at IS NULL ORDER BY occurred_at DESC")
    fun observeAllActive(): Flow<List<TransactionEntity>>

    @Query(
        """
        SELECT * FROM transactions
        WHERE deleted_at IS NULL AND occurred_at >= :startUtc AND occurred_at <= :endUtc
        ORDER BY occurred_at DESC
        """,
    )
    fun observeInRange(startUtc: String, endUtc: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deleted_at IS NULL ORDER BY occurred_at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransactionEntity?

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun countAllIncludingDeleted(): Int

    @Query("SELECT * FROM transactions ORDER BY occurred_at DESC")
    suspend fun getAllIncludingDeleted(): List<TransactionEntity>

    @Query(
        """
        SELECT merchant FROM transactions
        WHERE deleted_at IS NULL AND merchant IS NOT NULL AND TRIM(merchant) != ''
        GROUP BY merchant
        ORDER BY MAX(occurred_at) DESC
        LIMIT 50
        """,
    )
    fun observeRecentMerchants(): Flow<List<String>>

    @Query(
        """
        SELECT category_id FROM transactions
        WHERE deleted_at IS NULL AND type = :type AND category_id IS NOT NULL
        GROUP BY category_id
        ORDER BY MAX(occurred_at) DESC
        LIMIT 8
        """,
    )
    fun observeRecentCategoryIds(type: String): Flow<List<String>>

    @Query(
        """
        SELECT account_id AS accountId,
               SUM(CASE
                   WHEN type = 'income' THEN amount
                   WHEN type = 'refund' THEN amount
                   WHEN type = 'expense' THEN -amount
                   WHEN type = 'transfer' THEN -amount
                   ELSE 0
               END) AS netDelta
        FROM transactions
        WHERE deleted_at IS NULL
        GROUP BY account_id
        """,
    )
    fun observeOutgoingDeltas(): Flow<List<AccountDeltaProjection>>

    @Query(
        """
        SELECT to_account_id AS accountId,
               SUM(amount) AS netDelta
        FROM transactions
        WHERE deleted_at IS NULL AND type = 'transfer' AND to_account_id IS NOT NULL
        GROUP BY to_account_id
        """,
    )
    fun observeTransferInDeltas(): Flow<List<AccountDeltaProjection>>

    @Query(
        """
        SELECT COALESCE(SUM(CASE
            WHEN type = 'expense' THEN amount
            WHEN type = 'refund' THEN -amount
            ELSE 0
        END), 0) FROM transactions
        WHERE deleted_at IS NULL AND (type = 'expense' OR type = 'refund')
          AND occurred_at >= :startUtc AND occurred_at <= :endUtc
        """,
    )
    suspend fun sumExpenseInRange(startUtc: String, endUtc: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(CASE
            WHEN type = 'expense' THEN amount
            WHEN type = 'refund' THEN -amount
            ELSE 0
        END), 0) FROM transactions
        WHERE deleted_at IS NULL AND (type = 'expense' OR type = 'refund') AND category_id = :categoryId
          AND occurred_at >= :startUtc AND occurred_at <= :endUtc
        """,
    )
    suspend fun sumCategoryExpenseInRange(
        categoryId: String,
        startUtc: String,
        endUtc: String,
    ): Long

    @Query(
        """
        SELECT COALESCE(SUM(amount), 0) FROM transactions
        WHERE deleted_at IS NULL AND type = 'refund' AND refunded_tx_id = :originalTxId
        """,
    )
    suspend fun sumRefundedForOriginal(originalTxId: String): Long

    @Query("UPDATE transactions SET category_id = :toCategoryId, updated_at = :nowUtc WHERE category_id = :fromCategoryId AND deleted_at IS NULL")
    suspend fun migrateCategory(fromCategoryId: String, toCategoryId: String, nowUtc: String)

    @Query("UPDATE transactions SET category_id = :categoryId, updated_at = :nowUtc WHERE id IN (:ids) AND type != 'transfer'")
    suspend fun batchUpdateCategory(ids: List<String>, categoryId: String, nowUtc: String)

    @Query("UPDATE transactions SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id IN (:ids)")
    suspend fun batchSoftDelete(ids: List<String>, deletedAt: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tx: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(txs: List<TransactionEntity>)

    @Query("UPDATE transactions SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String)

    @Query("UPDATE transactions SET deleted_at = NULL, updated_at = :updatedAt WHERE id = :id")
    suspend fun restore(id: String, updatedAt: String)

    @Query("DELETE FROM transactions")
    suspend fun hardDeleteAll()
}

@Dao
interface TransactionTagDao {
    @Query("SELECT * FROM transaction_tags WHERE deleted_at IS NULL")
    fun observeAllActive(): Flow<List<TransactionTagEntity>>

    @Query("SELECT tag_id FROM transaction_tags WHERE transaction_id = :txId AND deleted_at IS NULL")
    suspend fun getTagIdsForTransaction(txId: String): List<String>

    @Query("SELECT * FROM transaction_tags")
    suspend fun getAllIncludingDeleted(): List<TransactionTagEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<TransactionTagEntity>)

    @Query("UPDATE transaction_tags SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE transaction_id = :txId AND deleted_at IS NULL")
    suspend fun softDeleteByTransaction(txId: String, deletedAt: String)

    @Query("UPDATE transaction_tags SET deleted_at = NULL, updated_at = :updatedAt WHERE transaction_id = :txId AND deleted_at = :deletedAt")
    suspend fun restoreByTransaction(txId: String, deletedAt: String, updatedAt: String)

    @Query("DELETE FROM transaction_tags")
    suspend fun hardDeleteAll()
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE deleted_at IS NULL")
    fun observeAllActive(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE transaction_id = :txId AND deleted_at IS NULL")
    suspend fun getForTransaction(txId: String): List<AttachmentEntity>

    @Query("SELECT * FROM attachments")
    suspend fun getAllIncludingDeleted(): List<AttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(attachment: AttachmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<AttachmentEntity>)

    @Query("UPDATE attachments SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE transaction_id = :txId AND deleted_at IS NULL")
    suspend fun softDeleteByTransaction(txId: String, deletedAt: String)

    @Query("UPDATE attachments SET deleted_at = NULL, updated_at = :updatedAt WHERE transaction_id = :txId AND deleted_at = :deletedAt")
    suspend fun restoreByTransaction(txId: String, deletedAt: String, updatedAt: String)

    @Query("UPDATE attachments SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun softDeleteById(id: String, deletedAt: String)

    @Query("DELETE FROM attachments")
    suspend fun hardDeleteAll()
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets WHERE deleted_at IS NULL AND period = :period")
    fun observeByPeriod(period: String): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets WHERE deleted_at IS NULL")
    fun observeAllActive(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets")
    suspend fun getAllIncludingDeleted(): List<BudgetEntity>

    @Query("SELECT * FROM budgets WHERE deleted_at IS NULL AND period = :period AND category_id IS NULL LIMIT 1")
    suspend fun getTotalBudgetForPeriod(period: String): BudgetEntity?

    @Query("SELECT * FROM budgets WHERE deleted_at IS NULL AND period = :period AND category_id = :categoryId LIMIT 1")
    suspend fun getCategoryBudgetForPeriod(period: String, categoryId: String): BudgetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(budget: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(budgets: List<BudgetEntity>)

    @Query("UPDATE budgets SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String)

    @Query("DELETE FROM budgets")
    suspend fun hardDeleteAll()
}

@Dao
interface RecurringBillDao {
    @Query("SELECT * FROM recurring_bills WHERE deleted_at IS NULL ORDER BY enabled DESC, next_due_at ASC")
    fun observeActive(): Flow<List<RecurringBillEntity>>

    @Query("SELECT * FROM recurring_bills WHERE deleted_at IS NULL AND enabled = 1 ORDER BY next_due_at ASC")
    suspend fun getEnabledOnce(): List<RecurringBillEntity>

    @Query("SELECT * FROM recurring_bills")
    suspend fun getAllIncludingDeleted(): List<RecurringBillEntity>

    @Query("SELECT * FROM recurring_bills WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): RecurringBillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bill: RecurringBillEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(bills: List<RecurringBillEntity>)

    @Query("UPDATE recurring_bills SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String)

    @Query("DELETE FROM recurring_bills")
    suspend fun hardDeleteAll()
}

@Dao
interface CandidateBillDao {
    @Query("SELECT * FROM candidate_bills WHERE deleted_at IS NULL ORDER BY created_at DESC")
    fun observeAllActive(): Flow<List<CandidateBillEntity>>

    @Query("SELECT COUNT(*) FROM candidate_bills WHERE deleted_at IS NULL AND status = 'pending'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM candidate_bills WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CandidateBillEntity?

    @Query(
        """
        SELECT * FROM candidate_bills
        WHERE deleted_at IS NULL AND source = :source AND parsed_amount = :amount
          AND parsed_time >= :windowStartIso AND parsed_time <= :windowEndIso
        LIMIT 1
        """,
    )
    suspend fun findDuplicateInWindow(
        source: String,
        amount: Long,
        windowStartIso: String,
        windowEndIso: String,
    ): CandidateBillEntity?

    @Query("SELECT * FROM candidate_bills ORDER BY created_at DESC")
    suspend fun getAllIncludingDeleted(): List<CandidateBillEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(candidate: CandidateBillEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(candidates: List<CandidateBillEntity>)

    @Query("DELETE FROM candidate_bills")
    suspend fun hardDeleteAll()
}

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules WHERE deleted_at IS NULL ORDER BY hit_count DESC")
    fun observeActive(): Flow<List<MerchantRuleEntity>>

    @Query("SELECT * FROM merchant_rules WHERE deleted_at IS NULL AND LOWER(merchant_key) = LOWER(:merchantKey) LIMIT 1")
    suspend fun findByMerchantKey(merchantKey: String): MerchantRuleEntity?

    @Query("SELECT * FROM merchant_rules")
    suspend fun getAllIncludingDeleted(): List<MerchantRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: MerchantRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rules: List<MerchantRuleEntity>)

    @Query("UPDATE merchant_rules SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String)

    @Query("DELETE FROM merchant_rules")
    suspend fun hardDeleteAll()
}

@Dao
interface AppMetaDao {
    @Query("SELECT * FROM app_meta WHERE id = 1 LIMIT 1")
    suspend fun getMeta(): AppMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(meta: AppMetaEntity)

    @Query("SELECT * FROM sync_ops ORDER BY lamport ASC")
    suspend fun getAllSyncOps(): List<SyncOpEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncOps(ops: List<SyncOpEntity>)

    @Query("DELETE FROM sync_ops")
    suspend fun hardDeleteAllSyncOps()
}

@Dao
interface QuickTemplateDao {
    @Query("SELECT * FROM quick_templates WHERE deleted_at IS NULL ORDER BY use_count DESC, sort_order ASC")
    fun observeActive(): Flow<List<QuickTemplateEntity>>

    @Query("SELECT * FROM quick_templates ORDER BY sort_order ASC")
    suspend fun getAllIncludingDeleted(): List<QuickTemplateEntity>

    @Query("SELECT * FROM quick_templates WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): QuickTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(template: QuickTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(templates: List<QuickTemplateEntity>)

    @Query("UPDATE quick_templates SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String)

    @Query("DELETE FROM quick_templates")
    suspend fun hardDeleteAll()
}

@Dao
interface SavingsGoalDao {
    @Query("SELECT * FROM savings_goals WHERE deleted_at IS NULL ORDER BY completed ASC, created_at DESC")
    fun observeActive(): Flow<List<SavingsGoalEntity>>

    @Query("SELECT * FROM savings_goals ORDER BY created_at DESC")
    suspend fun getAllIncludingDeleted(): List<SavingsGoalEntity>

    @Query("SELECT * FROM savings_goals WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SavingsGoalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(goal: SavingsGoalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(goals: List<SavingsGoalEntity>)

    @Query("UPDATE savings_goals SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: String, deletedAt: String)

    @Query("DELETE FROM savings_goals")
    suspend fun hardDeleteAll()
}
