package com.example.data.repo

import android.content.Context
import androidx.room.withTransaction
import com.example.core.DateTimeUtil
import com.example.core.ImageStorageHelper
import com.example.core.MoneyUtil
import com.example.core.NotificationHelper
import com.example.core.UuidV7
import com.example.quick.QuickLedgerWidgetProvider
import com.example.data.db.AccountEntity
import com.example.data.db.AttachmentEntity
import com.example.data.db.BudgetEntity
import com.example.data.db.CandidateBillEntity
import com.example.data.db.CandidateStatus
import com.example.data.db.CategoryEntity
import com.example.data.db.DefaultSeedData
import com.example.data.db.LedgerDatabase
import com.example.data.db.MerchantRuleEntity
import com.example.data.db.QuickTemplateEntity
import com.example.data.db.RecurringBillEntity
import com.example.data.db.SavingsGoalEntity
import com.example.data.db.TagEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionTagEntity
import com.example.data.db.TxSource
import com.example.data.db.TxType
import com.example.data.prefs.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AccountWithBalance(
    val account: AccountEntity,
    val currentBalance: Long,
)

data class BudgetStatus(
    val budget: BudgetEntity,
    val category: CategoryEntity?,
    val spent: Long,
    val remaining: Long,
    val ratio: Float,
)

sealed interface CategoryDeleteResult {
    data object Deleted : CategoryDeleteResult
    data class RequiresMigration(val txCount: Int, val subCount: Int) : CategoryDeleteResult
}

class LedgerRepository(
    private val context: Context,
    private val db: LedgerDatabase,
    val prefs: UserPreferences,
) {
    private val seedMutex = Mutex()
    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val tagDao = db.tagDao()
    private val txDao = db.transactionDao()
    private val txTagDao = db.transactionTagDao()
    private val attachmentDao = db.attachmentDao()
    private val budgetDao = db.budgetDao()
    private val recurringDao = db.recurringBillDao()
    private val candidateDao = db.candidateBillDao()
    private val merchantRuleDao = db.merchantRuleDao()
    private val appMetaDao = db.appMetaDao()
    private val quickTemplateDao = db.quickTemplateDao()
    private val savingsGoalDao = db.savingsGoalDao()

    val accountsWithBalanceFlow: Flow<List<AccountWithBalance>> = combine(
        accountDao.observeActive(),
        txDao.observeOutgoingDeltas(),
        txDao.observeTransferInDeltas(),
    ) { accounts, outDeltas, inDeltas ->
        val outMap = outDeltas.associateBy({ it.accountId }, { it.netDelta })
        val inMap = inDeltas.associateBy({ it.accountId }, { it.netDelta })
        accounts.map { acc ->
            val current = acc.initialBalance + (outMap[acc.id] ?: 0L) + (inMap[acc.id] ?: 0L)
            AccountWithBalance(acc, current)
        }
    }

    val categoriesFlow: Flow<List<CategoryEntity>> = categoryDao.observeActive()
    val tagsFlow: Flow<List<TagEntity>> = tagDao.observeActive()
    val allTransactionsFlow: Flow<List<TransactionEntity>> = txDao.observeAllActive()
    val recentTransactionsFlow: Flow<List<TransactionEntity>> = txDao.observeRecent(15)
    val transactionTagsFlow: Flow<List<TransactionTagEntity>> = txTagDao.observeAllActive()
    val attachmentsFlow: Flow<List<AttachmentEntity>> = attachmentDao.observeAllActive()
    val recurringBillsFlow: Flow<List<RecurringBillEntity>> = recurringDao.observeActive()
    val candidatesFlow: Flow<List<CandidateBillEntity>> = candidateDao.observeAllActive()
    val pendingCandidateCountFlow: Flow<Int> = candidateDao.observePendingCount()
    val merchantRulesFlow: Flow<List<MerchantRuleEntity>> = merchantRuleDao.observeActive()
    val recentMerchantsFlow: Flow<List<String>> = txDao.observeRecentMerchants()
    val quickTemplatesFlow: Flow<List<QuickTemplateEntity>> = quickTemplateDao.observeActive()
    val savingsGoalsFlow: Flow<List<SavingsGoalEntity>> = savingsGoalDao.observeActive()

    fun observeRecentCategoryIds(type: String): Flow<List<String>> = txDao.observeRecentCategoryIds(type)

    fun observeTransactionsInMonth(monthPeriod: String, startDay: Int = 1): Flow<List<TransactionEntity>> {
        val (start, end) = DateTimeUtil.cycleRangeUtcIso(monthPeriod, startDay)
        return txDao.observeInRange(start, end)
    }

    fun observeBudgetsWithStatus(monthPeriod: String, startDay: Int = 1): Flow<List<BudgetStatus>> {
        val (start, end) = DateTimeUtil.cycleRangeUtcIso(monthPeriod, startDay)
        return combine(
            budgetDao.observeByPeriod(monthPeriod),
            txDao.observeInRange(start, end),
            categoryDao.observeActive(),
        ) { budgets, txs, categories ->
            val catMap = categories.associateBy { it.id }
            val netSpendByCat = mutableMapOf<String?, Long>()
            var totalSpent = 0L
            txs.forEach { tx ->
                when (tx.type) {
                    TxType.EXPENSE -> {
                        totalSpent += tx.amount
                        netSpendByCat[tx.categoryId] = (netSpendByCat[tx.categoryId] ?: 0L) + tx.amount
                    }
                    TxType.REFUND -> {
                        totalSpent -= tx.amount
                        netSpendByCat[tx.categoryId] = (netSpendByCat[tx.categoryId] ?: 0L) - tx.amount
                    }
                }
            }
            val safeTotalSpent = totalSpent.coerceAtLeast(0L)
            val childrenByParent = categories.filter { it.parentId != null }.groupBy { it.parentId!! }

            budgets.map { budget ->
                val spent = if (budget.categoryId == null) {
                    safeTotalSpent
                } else {
                    val childIds = childrenByParent[budget.categoryId].orEmpty().map { it.id }
                    val rawCat = (netSpendByCat[budget.categoryId] ?: 0L) +
                        childIds.sumOf { cid -> netSpendByCat[cid] ?: 0L }
                    rawCat.coerceAtLeast(0L)
                }
                val remaining = budget.amount - spent
                val ratio = if (budget.amount > 0) spent.toFloat() / budget.amount.toFloat() else 0f
                BudgetStatus(
                    budget = budget,
                    category = budget.categoryId?.let { catMap[it] },
                    spent = spent,
                    remaining = remaining,
                    ratio = ratio,
                )
            }.sortedWith(compareBy<BudgetStatus> { it.budget.categoryId != null }.thenByDescending { it.ratio })
        }
    }

    suspend fun ensureInitialized() = seedMutex.withLock {
        val meta = appMetaDao.getMeta()
        val accounts = accountDao.getAllIncludingDeleted()
        val categories = categoryDao.getAllIncludingDeleted()
        val now = DateTimeUtil.nowUtcIso()

        if (meta == null) {
            appMetaDao.upsertMeta(DefaultSeedData.buildInitialMeta(now))
        }
        if (accounts.isEmpty() && categories.isEmpty()) {
            val seedAccounts = DefaultSeedData.buildDefaultAccounts(now)
            val seedCategories = DefaultSeedData.buildDefaultCategories(now)
            val seedTags = DefaultSeedData.buildDefaultTags(now)
            val seedTemplates = DefaultSeedData.buildDefaultTemplates(now, seedAccounts, seedCategories)
            db.withTransaction {
                accountDao.upsertAll(seedAccounts)
                categoryDao.upsertAll(seedCategories)
                tagDao.upsertAll(seedTags)
                quickTemplateDao.upsertAll(seedTemplates)
            }
            val currentPrefs = prefs.getSnapshot()
            if (currentPrefs.defaultAccountId.isBlank() && seedAccounts.isNotEmpty()) {
                prefs.setDefaultAccountId(seedAccounts.first().id)
            }
            if (currentPrefs.defaultExpenseCategoryId.isBlank()) {
                seedCategories.firstOrNull { it.type == TxType.EXPENSE && it.parentId == null }
                    ?.let { prefs.setDefaultExpenseCategoryId(it.id) }
            }
            if (currentPrefs.defaultIncomeCategoryId.isBlank()) {
                seedCategories.firstOrNull { it.type == TxType.INCOME && it.parentId == null }
                    ?.let { prefs.setDefaultIncomeCategoryId(it.id) }
            }
        }
    }

    suspend fun getOrCreateDeviceId(): String {
        val existing = appMetaDao.getMeta()
        if (existing != null && existing.deviceId.isNotBlank()) return existing.deviceId
        val created = DefaultSeedData.buildInitialMeta()
        appMetaDao.upsertMeta(created)
        return created.deviceId
    }

    suspend fun getTransactionById(id: String): TransactionEntity? = txDao.getById(id)

    suspend fun getTagIdsForTransaction(txId: String): List<String> = txTagDao.getTagIdsForTransaction(txId)

    suspend fun getAttachmentsForTransaction(txId: String): List<AttachmentEntity> =
        attachmentDao.getForTransaction(txId)

    suspend fun saveTransaction(
        existingId: String? = null,
        type: String,
        amountCents: Long,
        accountId: String,
        toAccountId: String?,
        categoryId: String?,
        occurredAtUtc: String,
        merchant: String?,
        note: String?,
        source: String = TxSource.MANUAL,
        paymentChannel: String? = null,
        candidateId: String? = null,
        refundedTxId: String? = null,
        tagIds: List<String> = emptyList(),
        attachments: List<AttachmentEntity> = emptyList(),
    ): String {
        val now = DateTimeUtil.nowUtcIso()
        val existing = existingId?.let { txDao.getById(it) }
        val txId = existing?.id ?: UuidV7.generate()
        val cleanMerchant = merchant?.trim()?.takeIf { it.isNotEmpty() }
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }

        val entity = TransactionEntity(
            id = txId,
            type = type,
            amount = amountCents,
            accountId = accountId,
            toAccountId = if (type == TxType.TRANSFER) toAccountId else null,
            categoryId = if (type == TxType.TRANSFER) null else categoryId,
            occurredAt = occurredAtUtc,
            merchant = cleanMerchant,
            note = cleanNote,
            source = existing?.source ?: source,
            paymentChannel = paymentChannel ?: existing?.paymentChannel,
            candidateId = existing?.candidateId ?: candidateId,
            refundedTxId = existing?.refundedTxId ?: refundedTxId,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            deletedAt = null,
        )

        db.withTransaction {
            txDao.upsert(entity)
            txTagDao.softDeleteByTransaction(txId, now)
            if (tagIds.isNotEmpty()) {
                val links = tagIds.distinct().map { tagId ->
                    TransactionTagEntity(
                        transactionId = txId,
                        tagId = tagId,
                        createdAt = now,
                        updatedAt = now,
                        deletedAt = null,
                    )
                }
                txTagDao.upsertAll(links)
            }
            attachmentDao.softDeleteByTransaction(txId, now)
            if (attachments.isNotEmpty()) {
                val normalized = attachments.take(3).map { att ->
                    att.copy(
                        transactionId = txId,
                        updatedAt = now,
                        deletedAt = null,
                    )
                }
                attachmentDao.upsertAll(normalized)
            }
        }

        if (type == TxType.EXPENSE) {
            checkBudgetThresholds(occurredAtUtc, categoryId)
        }
        if (cleanMerchant != null && (type == TxType.EXPENSE || type == TxType.INCOME) && categoryId != null) {
            learnMerchantRule(cleanMerchant, categoryId, accountId)
        }
        QuickLedgerWidgetProvider.refreshAll(context)
        return txId
    }

    suspend fun getAlreadyRefundedCents(originalTxId: String): Long =
        txDao.sumRefundedForOriginal(originalTxId)

    suspend fun recordRefund(
        originalTx: TransactionEntity,
        refundAmountCents: Long,
        receiveAccountId: String,
        note: String? = null,
    ): String {
        val cleanNote = note?.trim()?.takeIf { it.isNotEmpty() }
            ?: "原路退款：${originalTx.merchant ?: originalTx.note ?: "消费"}"
        return saveTransaction(
            type = TxType.REFUND,
            amountCents = refundAmountCents,
            accountId = receiveAccountId,
            toAccountId = null,
            categoryId = originalTx.categoryId,
            occurredAtUtc = DateTimeUtil.nowUtcIso(),
            merchant = originalTx.merchant,
            note = cleanNote,
            source = TxSource.MANUAL,
            paymentChannel = originalTx.paymentChannel,
            refundedTxId = originalTx.id,
        )
    }

    suspend fun batchUpdateCategory(txIds: List<String>, categoryId: String) {
        if (txIds.isEmpty()) return
        txDao.batchUpdateCategory(txIds, categoryId, DateTimeUtil.nowUtcIso())
    }

    suspend fun batchAddTag(txIds: List<String>, tagId: String) {
        if (txIds.isEmpty()) return
        val now = DateTimeUtil.nowUtcIso()
        val items = txIds.map { txId ->
            TransactionTagEntity(
                transactionId = txId,
                tagId = tagId,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            )
        }
        txTagDao.upsertAll(items)
    }

    suspend fun batchSoftDeleteTransactions(txIds: List<String>) {
        if (txIds.isEmpty()) return
        val now = DateTimeUtil.nowUtcIso()
        db.withTransaction {
            txDao.batchSoftDelete(txIds, now)
            txIds.forEach { id ->
                txTagDao.softDeleteByTransaction(id, now)
                attachmentDao.softDeleteByTransaction(id, now)
            }
        }
        QuickLedgerWidgetProvider.refreshAll(context)
    }

    suspend fun softDeleteTransaction(id: String) {
        val now = DateTimeUtil.nowUtcIso()
        db.withTransaction {
            txDao.softDelete(id, now)
            txTagDao.softDeleteByTransaction(id, now)
            attachmentDao.softDeleteByTransaction(id, now)
        }
        QuickLedgerWidgetProvider.refreshAll(context)
    }

    suspend fun restoreTransaction(id: String) {
        val now = DateTimeUtil.nowUtcIso()
        db.withTransaction {
            val prevDeletedAt = txDao.getById(id)?.deletedAt
            txDao.restore(id, now)
            if (prevDeletedAt != null) {
                txTagDao.restoreByTransaction(id, prevDeletedAt, now)
                attachmentDao.restoreByTransaction(id, prevDeletedAt, now)
            }
        }
        QuickLedgerWidgetProvider.refreshAll(context)
    }

    private suspend fun checkBudgetThresholds(occurredAtUtc: String, categoryId: String?) {
        val snapshot = prefs.getSnapshot()
        if (!snapshot.budgetAlertsEnabled) return
        val period = DateTimeUtil.cyclePeriodOf(DateTimeUtil.parseUtcIsoToMillis(occurredAtUtc), snapshot.billingCycleStartDay)
        val (start, end) = DateTimeUtil.cycleRangeUtcIso(period, snapshot.billingCycleStartDay)
        val sym = snapshot.currencySymbol

        val totalBudget = budgetDao.getTotalBudgetForPeriod(period)
        if (totalBudget != null && totalBudget.amount > 0) {
            val spent = txDao.sumExpenseInRange(start, end)
            val pct = (spent * 100 / totalBudget.amount).toInt()
            if (pct >= 100) {
                val key = "${period}:total:100"
                if (!prefs.hasAlertedBudgetKey(key)) {
                    prefs.markAlertedBudgetKey(key)
                    NotificationHelper.showBudgetAlert(
                        context = context,
                        title = "本月总预算已超支 (${pct}%)",
                        body = "本月已支出 ${MoneyUtil.formatCents(spent, sym)}，超出预算 ${MoneyUtil.formatCents(totalBudget.amount, sym)}",
                        notificationId = 3001,
                    )
                }
            } else if (pct >= 80) {
                val key = "${period}:total:80"
                if (!prefs.hasAlertedBudgetKey(key)) {
                    prefs.markAlertedBudgetKey(key)
                    NotificationHelper.showBudgetAlert(
                        context = context,
                        title = "本月总预算预警 (${pct}%)",
                        body = "本月已支出 ${MoneyUtil.formatCents(spent, sym)}，接近预算上限 ${MoneyUtil.formatCents(totalBudget.amount, sym)}",
                        notificationId = 3002,
                    )
                }
            }
        }

        if (categoryId != null) {
            val cat = categoryDao.getById(categoryId)
            val targetCatId = cat?.parentId ?: categoryId
            val catBudget = budgetDao.getCategoryBudgetForPeriod(period, targetCatId)
                ?: budgetDao.getCategoryBudgetForPeriod(period, categoryId)
            if (catBudget != null && catBudget.amount > 0) {
                val allCats = categoryDao.observeActive().first()
                val childIds = allCats.filter { it.parentId == catBudget.categoryId }.map { it.id }
                var catSpent = txDao.sumCategoryExpenseInRange(catBudget.categoryId!!, start, end)
                childIds.forEach { cid ->
                    catSpent += txDao.sumCategoryExpenseInRange(cid, start, end)
                }
                val catPct = (catSpent * 100 / catBudget.amount).toInt()
                val catName = allCats.find { it.id == catBudget.categoryId }?.name ?: "分类"
                if (catPct >= 100) {
                    val key = "${period}:${catBudget.categoryId}:100"
                    if (!prefs.hasAlertedBudgetKey(key)) {
                        prefs.markAlertedBudgetKey(key)
                        NotificationHelper.showBudgetAlert(
                            context = context,
                            title = "「$catName」预算已超支 (${catPct}%)",
                            body = "已支出 ${MoneyUtil.formatCents(catSpent, sym)} / 预算 ${MoneyUtil.formatCents(catBudget.amount, sym)}",
                            notificationId = 10_000 + (catBudget.categoryId.hashCode() and 0x0FFF),
                        )
                    }
                } else if (catPct >= 80) {
                    val key = "${period}:${catBudget.categoryId}:80"
                    if (!prefs.hasAlertedBudgetKey(key)) {
                        prefs.markAlertedBudgetKey(key)
                        NotificationHelper.showBudgetAlert(
                            context = context,
                            title = "「$catName」预算预警 (${catPct}%)",
                            body = "已支出 ${MoneyUtil.formatCents(catSpent, sym)} / 预算 ${MoneyUtil.formatCents(catBudget.amount, sym)}",
                            notificationId = 15_000 + (catBudget.categoryId.hashCode() and 0x0FFF),
                        )
                    }
                }
            }
        }
    }

    suspend fun upsertAccount(account: AccountEntity) {
        accountDao.upsert(account.copy(updatedAt = DateTimeUtil.nowUtcIso()))
    }

    suspend fun toggleArchiveAccount(accountId: String, archived: Boolean) {
        val acc = accountDao.getById(accountId) ?: return
        accountDao.upsert(acc.copy(archived = archived, updatedAt = DateTimeUtil.nowUtcIso()))
    }

    suspend fun upsertCategory(category: CategoryEntity) {
        categoryDao.upsert(category.copy(updatedAt = DateTimeUtil.nowUtcIso()))
    }

    /**
     * Idempotently inserts any newly added default L1/L2 categories (e.g. 早餐/午餐/晚餐/外卖/宠物)
     * without modifying or duplicating existing user categories.
     */
    suspend fun expandMissingDefaultCategories(): Int {
        val now = DateTimeUtil.nowUtcIso()
        val defaults = DefaultSeedData.buildDefaultCategories(now)
        val existing = categoryDao.observeActive().first().toMutableList()
        var addedCount = 0

        db.withTransaction {
            // Pass 1: ensure L1 parent categories exist
            val parentIdMap = mutableMapOf<String, String>()
            for (cat in defaults.filter { it.parentId == null }) {
                val found = existing.firstOrNull { it.type == cat.type && it.parentId == null && it.name == cat.name }
                if (found != null) {
                    parentIdMap[cat.id] = found.id
                } else {
                    categoryDao.upsert(cat)
                    existing += cat
                    parentIdMap[cat.id] = cat.id
                    addedCount++
                }
            }
            // Pass 2: ensure L2 child categories exist
            for (cat in defaults.filter { it.parentId != null }) {
                val mappedParentId = cat.parentId?.let { parentIdMap[it] } ?: continue
                val exists = existing.any { it.type == cat.type && it.parentId == mappedParentId && it.name == cat.name }
                if (!exists) {
                    val inserted = cat.copy(parentId = mappedParentId)
                    categoryDao.upsert(inserted)
                    existing += inserted
                    addedCount++
                }
            }
        }
        return addedCount
    }

    suspend fun deleteCategorySafely(categoryId: String): CategoryDeleteResult {
        val txCount = categoryDao.countTransactionsUsingCategory(categoryId)
        val subCount = categoryDao.countSubcategories(categoryId)
        if (txCount > 0 || subCount > 0) {
            return CategoryDeleteResult.RequiresMigration(txCount, subCount)
        }
        val cat = categoryDao.getById(categoryId) ?: return CategoryDeleteResult.Deleted
        val now = DateTimeUtil.nowUtcIso()
        categoryDao.upsert(cat.copy(deletedAt = now, updatedAt = now))
        return CategoryDeleteResult.Deleted
    }

    suspend fun migrateAndDeleteCategory(fromCategoryId: String, toCategoryId: String) {
        val now = DateTimeUtil.nowUtcIso()
        val all = categoryDao.observeActive().first()
        val children = all.filter { it.parentId == fromCategoryId }
        db.withTransaction {
            txDao.migrateCategory(fromCategoryId, toCategoryId, now)
            children.forEach { child ->
                txDao.migrateCategory(child.id, toCategoryId, now)
                categoryDao.upsert(child.copy(deletedAt = now, updatedAt = now))
            }
            categoryDao.getById(fromCategoryId)?.let { cat ->
                categoryDao.upsert(cat.copy(deletedAt = now, updatedAt = now))
            }
        }
    }

    suspend fun upsertTag(tag: TagEntity) {
        tagDao.upsert(tag.copy(updatedAt = DateTimeUtil.nowUtcIso()))
    }

    suspend fun softDeleteTag(tag: TagEntity) {
        val now = DateTimeUtil.nowUtcIso()
        tagDao.upsert(tag.copy(deletedAt = now, updatedAt = now))
    }

    suspend fun upsertBudget(period: String, categoryId: String?, amountCents: Long) {
        val now = DateTimeUtil.nowUtcIso()
        val existing = if (categoryId == null) {
            budgetDao.getTotalBudgetForPeriod(period)
        } else {
            budgetDao.getCategoryBudgetForPeriod(period, categoryId)
        }
        val entity = if (existing != null) {
            existing.copy(amount = amountCents, updatedAt = now, deletedAt = null)
        } else {
            BudgetEntity(
                id = UuidV7.generate(),
                period = period,
                categoryId = categoryId,
                amount = amountCents,
                createdAt = now,
                updatedAt = now,
            )
        }
        budgetDao.upsert(entity)
    }

    suspend fun deleteBudget(budgetId: String) {
        budgetDao.softDelete(budgetId, DateTimeUtil.nowUtcIso())
    }

    suspend fun upsertRecurringBill(bill: RecurringBillEntity) {
        recurringDao.upsert(bill.copy(updatedAt = DateTimeUtil.nowUtcIso()))
    }

    suspend fun softDeleteRecurringBill(id: String) {
        recurringDao.softDelete(id, DateTimeUtil.nowUtcIso())
    }

    suspend fun confirmRecurringBill(billId: String, overrideAmountCents: Long? = null): String? {
        val bill = recurringDao.getById(billId) ?: return null
        val amount = overrideAmountCents ?: bill.amount
        val now = DateTimeUtil.nowUtcIso()
        val txId = saveTransaction(
            type = bill.type,
            amountCents = amount,
            accountId = bill.accountId,
            toAccountId = bill.toAccountId,
            categoryId = bill.categoryId,
            occurredAtUtc = now,
            merchant = bill.name,
            note = "周期账单入账",
            source = TxSource.RECURRING,
        )
        val nextDue = DateTimeUtil.advanceDueUtcIso(bill.nextDueAt, bill.rule, bill.intervalDays)
        recurringDao.upsert(bill.copy(nextDueAt = nextDue, updatedAt = now))
        return txId
    }

    suspend fun skipRecurringBill(billId: String) {
        val bill = recurringDao.getById(billId) ?: return
        val nextDue = DateTimeUtil.advanceDueUtcIso(bill.nextDueAt, bill.rule, bill.intervalDays)
        recurringDao.upsert(bill.copy(nextDueAt = nextDue, updatedAt = DateTimeUtil.nowUtcIso()))
    }

    suspend fun getEnabledRecurringBills(): List<RecurringBillEntity> = recurringDao.getEnabledOnce()

    suspend fun findDuplicateCandidate(
        source: String,
        amountCents: Long,
        parsedTimeUtc: String,
        merchant: String? = null,
    ): CandidateBillEntity? {
        val centerMillis = DateTimeUtil.parseUtcIsoToMillis(parsedTimeUtc)
        val windowStart = DateTimeUtil.formatUtcIso(centerMillis - 5 * 60 * 1000L)
        val windowEnd = DateTimeUtil.formatUtcIso(centerMillis + 5 * 60 * 1000L)
        val existing = candidateDao.findDuplicateInWindow(source, amountCents, windowStart, windowEnd)
            ?: return null
        val incMerchant = merchant?.trim()?.takeIf { it.isNotEmpty() }
        val exMerchant = existing.parsedMerchant?.trim()?.takeIf { it.isNotEmpty() }
        if (incMerchant != null && exMerchant != null && !incMerchant.equals(exMerchant, ignoreCase = true)) {
            return null
        }
        return existing
    }

    suspend fun insertCandidateIfNotDuplicate(candidate: CandidateBillEntity): Boolean {
        val parsedAmount = candidate.parsedAmount
        if (parsedAmount != null) {
            val dup = findDuplicateCandidate(
                source = candidate.source,
                amountCents = parsedAmount,
                parsedTimeUtc = candidate.parsedTime,
                merchant = candidate.parsedMerchant,
            )
            if (dup != null) return false
        }
        insertCandidate(candidate)
        return true
    }

    suspend fun insertCandidate(candidate: CandidateBillEntity) {
        candidateDao.upsert(candidate)
        QuickLedgerWidgetProvider.refreshAll(context)
    }

    suspend fun getCandidateById(id: String): CandidateBillEntity? = candidateDao.getById(id)

    suspend fun confirmCandidate(
        candidateId: String,
        type: String,
        amountCents: Long,
        accountId: String,
        toAccountId: String?,
        categoryId: String?,
        merchant: String?,
        note: String?,
    ): String? {
        val candidate = candidateDao.getById(candidateId) ?: return null
        val txId = saveTransaction(
            type = type,
            amountCents = amountCents,
            accountId = accountId,
            toAccountId = toAccountId,
            categoryId = categoryId,
            occurredAtUtc = candidate.parsedTime,
            merchant = merchant,
            note = note,
            source = candidate.source,
            paymentChannel = candidate.paymentChannel,
            candidateId = candidate.id,
        )
        candidateDao.upsert(
            candidate.copy(
                status = CandidateStatus.CONFIRMED,
                transactionId = txId,
                parsedAmount = amountCents,
                parsedMerchant = merchant,
                parsedType = type,
                updatedAt = DateTimeUtil.nowUtcIso(),
            ),
        )
        QuickLedgerWidgetProvider.refreshAll(context)
        return txId
    }

    suspend fun ignoreCandidate(candidateId: String) {
        val candidate = candidateDao.getById(candidateId) ?: return
        candidateDao.upsert(
            candidate.copy(
                status = CandidateStatus.IGNORED,
                updatedAt = DateTimeUtil.nowUtcIso(),
            ),
        )
        QuickLedgerWidgetProvider.refreshAll(context)
    }

    suspend fun quickConfirmCandidateAuto(candidate: CandidateBillEntity): String? {
        val amount = candidate.parsedAmount ?: return null
        if (amount <= 0L) return null
        val activeAccounts = accountDao.observeActive().first().filter { !it.archived }
        if (activeAccounts.isEmpty()) return null
        val cats = categoryDao.observeActive().first()
        val snap = prefs.getSnapshot()
        val rule = findMerchantRule(candidate.parsedMerchant)

        val accountId = rule?.accountId?.takeIf { id -> activeAccounts.any { it.id == id } }
            ?: candidate.parsedAccountHint?.let { hint ->
                activeAccounts.firstOrNull { it.name.contains(hint, ignoreCase = true) }?.id
            }
            ?: snap.defaultAccountId.takeIf { id -> activeAccounts.any { it.id == id } }
            ?: activeAccounts.first().id

        val txType = if (candidate.parsedType == TxType.INCOME) TxType.INCOME else TxType.EXPENSE
        val categoryId = rule?.categoryId?.takeIf { id -> cats.any { it.id == id && it.type == txType } }
            ?: if (txType == TxType.INCOME) {
                snap.defaultIncomeCategoryId.takeIf { id -> cats.any { it.id == id } }
                    ?: cats.firstOrNull { it.type == TxType.INCOME && it.parentId == null }?.id
            } else {
                snap.defaultExpenseCategoryId.takeIf { id -> cats.any { it.id == id } }
                    ?: cats.firstOrNull { it.type == TxType.EXPENSE && it.parentId == null }?.id
            }

        return confirmCandidate(
            candidateId = candidate.id,
            type = txType,
            amountCents = amount,
            accountId = accountId,
            toAccountId = null,
            categoryId = categoryId,
            merchant = candidate.parsedMerchant,
            note = candidate.rawText.take(60),
        )
    }

    suspend fun findMerchantRule(merchant: String?): MerchantRuleEntity? {
        if (merchant.isNullOrBlank()) return null
        return merchantRuleDao.findByMerchantKey(merchant.trim())
    }

    suspend fun learnMerchantRule(merchantKey: String, categoryId: String, accountId: String) {
        val key = merchantKey.trim()
        if (key.isEmpty()) return
        val now = DateTimeUtil.nowUtcIso()
        val existing = merchantRuleDao.findByMerchantKey(key)
        if (existing != null) {
            merchantRuleDao.upsert(
                existing.copy(
                    categoryId = categoryId,
                    accountId = accountId,
                    hitCount = existing.hitCount + 1,
                    updatedAt = now,
                    deletedAt = null,
                ),
            )
        } else {
            merchantRuleDao.upsert(
                MerchantRuleEntity(
                    id = UuidV7.generate(),
                    merchantKey = key,
                    categoryId = categoryId,
                    accountId = accountId,
                    hitCount = 1,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    suspend fun saveQuickTemplate(template: QuickTemplateEntity) {
        quickTemplateDao.upsert(template.copy(updatedAt = DateTimeUtil.nowUtcIso()))
        QuickLedgerWidgetProvider.refreshAll(context)
    }

    suspend fun softDeleteQuickTemplate(id: String) {
        quickTemplateDao.softDelete(id, DateTimeUtil.nowUtcIso())
        QuickLedgerWidgetProvider.refreshAll(context)
    }

    suspend fun logQuickTemplate(template: QuickTemplateEntity, overrideAmountCents: Long? = null): String {
        val now = DateTimeUtil.nowUtcIso()
        val txId = saveTransaction(
            type = template.type,
            amountCents = overrideAmountCents ?: template.amount,
            accountId = template.accountId,
            toAccountId = template.toAccountId,
            categoryId = template.categoryId,
            occurredAtUtc = now,
            merchant = template.merchant ?: template.name,
            note = template.note ?: "快捷模板：${template.name}",
            source = TxSource.MANUAL,
        )
        quickTemplateDao.upsert(
            template.copy(
                useCount = template.useCount + 1,
                updatedAt = now,
            ),
        )
        return txId
    }

    suspend fun markReimbursed(expenseTx: TransactionEntity, receiveAccountId: String): String {
        val now = DateTimeUtil.nowUtcIso()
        // Standard accounting: reimbursement offsets the original expense rather than inflating Income & Expense.
        val offsetTxId = saveTransaction(
            type = TxType.REFUND,
            amountCents = expenseTx.amount,
            accountId = receiveAccountId,
            toAccountId = null,
            categoryId = expenseTx.categoryId,
            occurredAtUtc = now,
            merchant = expenseTx.merchant ?: "报销冲抵",
            note = "报销冲抵：${expenseTx.note ?: expenseTx.merchant ?: "消费"}",
            source = TxSource.MANUAL,
            paymentChannel = expenseTx.paymentChannel,
            refundedTxId = expenseTx.id,
        )
        // Remove '可报销' tag from original expense so it's no longer pending
        val allTags = tagDao.observeActive().first()
        val reimbTagId = allTags.firstOrNull { it.name.contains("报销") }?.id
        if (reimbTagId != null) {
            val currentTags = txTagDao.getTagIdsForTransaction(expenseTx.id).filter { it != reimbTagId }
            txTagDao.softDeleteByTransaction(expenseTx.id, now)
            if (currentTags.isNotEmpty()) {
                txTagDao.upsertAll(
                    currentTags.map { tid ->
                        TransactionTagEntity(expenseTx.id, tid, now, now, null)
                    },
                )
            }
        }
        return offsetTxId
    }

    suspend fun upsertMerchantRule(rule: MerchantRuleEntity) {
        merchantRuleDao.upsert(rule.copy(updatedAt = DateTimeUtil.nowUtcIso(), deletedAt = null))
    }

    suspend fun softDeleteMerchantRule(id: String) {
        merchantRuleDao.softDelete(id, DateTimeUtil.nowUtcIso())
    }

    suspend fun upsertSavingsGoal(goal: SavingsGoalEntity) {
        savingsGoalDao.upsert(goal.copy(updatedAt = DateTimeUtil.nowUtcIso(), deletedAt = null))
    }

    suspend fun softDeleteSavingsGoal(id: String) {
        savingsGoalDao.softDelete(id, DateTimeUtil.nowUtcIso())
    }

    suspend fun contributeSavingsGoal(goalId: String, deltaCents: Long) {
        val goal = savingsGoalDao.getById(goalId) ?: return
        val nextSaved = (goal.savedAmount + deltaCents).coerceAtLeast(0L)
        savingsGoalDao.upsert(
            goal.copy(
                savedAmount = nextSaved,
                completed = nextSaved >= goal.targetAmount,
                updatedAt = DateTimeUtil.nowUtcIso(),
            ),
        )
    }

    fun getStorageStats(): ImageStorageHelper.StorageStats =
        ImageStorageHelper.calculateStorageStats(context)

    suspend fun cleanupOrphanedFiles(): Int {
        val activePaths = attachmentDao.observeAllActive().first()
            .map { it.localPath }
            .toSet()
        return ImageStorageHelper.cleanupOrphanedFiles(context, activePaths)
    }

    suspend fun clearAllUserData() {
        db.withTransaction {
            txTagDao.hardDeleteAll()
            attachmentDao.hardDeleteAll()
            txDao.hardDeleteAll()
            budgetDao.hardDeleteAll()
            recurringDao.hardDeleteAll()
            candidateDao.hardDeleteAll()
            merchantRuleDao.hardDeleteAll()
            quickTemplateDao.hardDeleteAll()
            savingsGoalDao.hardDeleteAll()
            tagDao.hardDeleteAll()
            categoryDao.hardDeleteAll()
            accountDao.hardDeleteAll()
            appMetaDao.hardDeleteAllSyncOps()
        }
        ImageStorageHelper.cleanupOrphanedFiles(context, emptySet())
        ensureInitialized()
        QuickLedgerWidgetProvider.refreshAll(context)
    }
}
