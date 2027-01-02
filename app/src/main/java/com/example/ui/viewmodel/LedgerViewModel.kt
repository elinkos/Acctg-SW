package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.autocapture.BillParserEngine
import com.example.autocapture.DefaultParsingRules
import com.example.autocapture.ParseOutcome
import com.example.autocapture.ParsingRule
import com.example.autocapture.ParsingRuleSet
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.SecurityUtil
import com.example.core.UuidV7
import com.example.data.backup.CsvImportPreview
import com.example.data.backup.CsvImportResult
import com.example.data.backup.CsvTemplateType
import com.example.data.backup.ImportConflictMode
import com.example.data.backup.JsonImportPreview
import com.example.data.backup.SnapshotFileInfo
import com.example.data.db.AccountEntity
import com.example.data.db.AttachmentEntity
import com.example.data.db.CandidateBillEntity
import com.example.data.db.CandidateStatus
import com.example.data.db.CategoryEntity
import com.example.data.db.MerchantRuleEntity
import com.example.data.db.QuickTemplateEntity
import com.example.data.db.RecurringBillEntity
import com.example.data.db.SavingsGoalEntity
import com.example.data.db.TagEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionTagEntity
import com.example.data.db.TxSource
import com.example.data.db.TxType
import com.example.data.prefs.UserPrefsSnapshot
import com.example.data.repo.AccountWithBalance
import com.example.data.repo.BudgetStatus
import com.example.data.repo.CategoryDeleteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

data class SharedImageDraft(
    val localPath: String,
    val mime: String,
    val sizeBytes: Long,
    val ocrText: String,
    val parsedOutcome: ParseOutcome?,
)

data class TransactionFilterState(
    val query: String = "",
    val monthPeriod: String? = DateTimeUtil.currentMonthPeriod(),
    val type: String? = null,
    val accountId: String? = null,
    val categoryId: String? = null,
    val tagId: String? = null,
    val source: String? = null,
    val paymentChannel: String? = null,
    val sortByAmountDesc: Boolean = false,
)

data class HomeSummaryUi(
    val monthPeriod: String,
    val monthIncome: Long,
    val monthExpense: Long,
    val monthNet: Long,
    val totalAssets: Long,
    val totalLiabilities: Long,
    val netWorth: Long,
    val totalBudgetStatus: BudgetStatus?,
    val pendingCandidateCount: Int,
    val dueRecurringBills: List<RecurringBillEntity>,
    val recentTransactions: List<TransactionEntity>,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LedgerViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val repository = container.repository
    private val backupService = container.backupService
    private val snapshotService = container.snapshotService
    val preferences = container.preferences
    private val bulkConfirmRunning = AtomicBoolean(false)
    private var filterMonthManuallySet = false

    val prefsState: StateFlow<UserPrefsSnapshot> = preferences.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPrefsSnapshot())

    val parsingRuleSet: StateFlow<ParsingRuleSet> = prefsState
        .map { it.parsingRulesJson }
        .distinctUntilChanged()
        .map { DefaultParsingRules.fromJson(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DefaultParsingRules.defaultRuleSet)

    val accountsWithBalance: StateFlow<List<AccountWithBalance>> = repository.accountsWithBalanceFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = repository.categoriesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tags: StateFlow<List<TagEntity>> = repository.tagsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTransactions: StateFlow<List<TransactionEntity>> = repository.allTransactionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactionTags: StateFlow<List<TransactionTagEntity>> = repository.transactionTagsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val attachments: StateFlow<List<AttachmentEntity>> = repository.attachmentsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recurringBills: StateFlow<List<RecurringBillEntity>> = repository.recurringBillsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val candidates: StateFlow<List<CandidateBillEntity>> = repository.candidatesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingCandidateCount: StateFlow<Int> = repository.pendingCandidateCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val merchantRules: StateFlow<List<MerchantRuleEntity>> = repository.merchantRulesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentMerchants: StateFlow<List<String>> = repository.recentMerchantsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentExpenseCategoryIds: StateFlow<List<String>> = repository.observeRecentCategoryIds(TxType.EXPENSE)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentIncomeCategoryIds: StateFlow<List<String>> = repository.observeRecentCategoryIds(TxType.INCOME)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val quickTemplates: StateFlow<List<QuickTemplateEntity>> = repository.quickTemplatesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savingsGoals: StateFlow<List<SavingsGoalEntity>> = repository.savingsGoalsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedMonthOverride = MutableStateFlow<String?>(null)
    val selectedMonth: StateFlow<String> = combine(_selectedMonthOverride, prefsState) { override, prefs ->
        override ?: DateTimeUtil.currentCyclePeriod(prefs.billingCycleStartDay)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DateTimeUtil.currentMonthPeriod())

    val selectedMonthBudgets: StateFlow<List<BudgetStatus>> = combine(selectedMonth, prefsState) { month, prefs ->
        month to prefs.billingCycleStartDay
    }.flatMapLatest { (month, startDay) ->
        repository.observeBudgetsWithStatus(month, startDay)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val currentCycleFlow = prefsState
        .map { DateTimeUtil.currentCyclePeriod(it.billingCycleStartDay) to it.billingCycleStartDay }
        .distinctUntilChanged()

    private val currentMonthTransactions = currentCycleFlow.flatMapLatest { (period, startDay) ->
        repository.observeTransactionsInMonth(period, startDay)
    }
    private val currentMonthBudgets = currentCycleFlow.flatMapLatest { (period, startDay) ->
        repository.observeBudgetsWithStatus(period, startDay)
    }

    val homeSummary: StateFlow<HomeSummaryUi> = combine(
        currentMonthTransactions,
        accountsWithBalance,
        currentMonthBudgets,
        pendingCandidateCount,
        recurringBills,
        repository.recentTransactionsFlow,
        currentCycleFlow,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val monthTxs = values[0] as List<TransactionEntity>
        @Suppress("UNCHECKED_CAST")
        val accounts = values[1] as List<AccountWithBalance>
        @Suppress("UNCHECKED_CAST")
        val budgets = values[2] as List<BudgetStatus>
        val pendingCount = values[3] as Int
        @Suppress("UNCHECKED_CAST")
        val recurring = values[4] as List<RecurringBillEntity>
        @Suppress("UNCHECKED_CAST")
        val recentTxs = values[5] as List<TransactionEntity>
        @Suppress("UNCHECKED_CAST")
        val cyclePair = values[6] as Pair<String, Int>

        val income = monthTxs.filter { it.type == TxType.INCOME }.sumOf { it.amount }
        val grossExpense = monthTxs.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
        val refunds = monthTxs.filter { it.type == TxType.REFUND }.sumOf { it.amount }
        // Standard accounting: do NOT clamp net expense to 0; cross-period refunds keep Net Worth identity exact.
        val expense = grossExpense - refunds

        var totalAssets = 0L
        var totalLiabilities = 0L
        accounts.filter { !it.account.archived && it.account.includeInAssets }.forEach { ab ->
            if (ab.account.type == com.example.data.db.AccountType.CREDIT_CARD) {
                totalLiabilities -= ab.currentBalance
            } else if (ab.currentBalance >= 0) {
                totalAssets += ab.currentBalance
            } else {
                totalLiabilities += kotlin.math.abs(ab.currentBalance)
            }
        }

        val nowMs = System.currentTimeMillis()
        val dueSoon = recurring.filter { bill ->
            if (!bill.enabled) return@filter false
            val dueMs = DateTimeUtil.parseUtcIsoToMillis(bill.nextDueAt)
            val threshold = dueMs - bill.remindDays * 24L * 3600L * 1000L
            nowMs >= threshold
        }

        HomeSummaryUi(
            monthPeriod = cyclePair.first,
            monthIncome = income,
            monthExpense = expense,
            monthNet = income - expense,
            totalAssets = totalAssets,
            totalLiabilities = totalLiabilities,
            netWorth = totalAssets - totalLiabilities,
            totalBudgetStatus = budgets.firstOrNull { it.budget.categoryId == null },
            pendingCandidateCount = pendingCount,
            dueRecurringBills = dueSoon,
            recentTransactions = recentTxs,
        )
    }.flowOn(Dispatchers.Default).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        HomeSummaryUi(
            monthPeriod = DateTimeUtil.currentMonthPeriod(),
            monthIncome = 0L,
            monthExpense = 0L,
            monthNet = 0L,
            totalAssets = 0L,
            totalLiabilities = 0L,
            netWorth = 0L,
            totalBudgetStatus = null,
            pendingCandidateCount = 0,
            dueRecurringBills = emptyList(),
            recentTransactions = emptyList(),
        ),
    )

    private val _filterState = MutableStateFlow(TransactionFilterState())
    val filterState: StateFlow<TransactionFilterState> = _filterState.asStateFlow()

    init {
        viewModelScope.launch {
            val initialPrefs = preferences.prefsFlow.first()
            if (!filterMonthManuallySet && initialPrefs.billingCycleStartDay != 1) {
                val cycle = DateTimeUtil.currentCyclePeriod(initialPrefs.billingCycleStartDay)
                _filterState.update { it.copy(monthPeriod = cycle) }
            }
        }
    }

    private val nonQueryFilter = _filterState
        .map { it.copy(query = "") }
        .distinctUntilChanged()

    private val debouncedQuery = _filterState
        .map { it.query }
        .distinctUntilChanged()
        .debounce { q -> if (q.isEmpty()) 0L else 150L }

    val filteredTransactions: StateFlow<List<TransactionEntity>> = combine(
        allTransactions,
        transactionTags,
        nonQueryFilter,
        debouncedQuery,
        categories,
        accountsWithBalance,
        prefsState,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val txs = values[0] as List<TransactionEntity>
        @Suppress("UNCHECKED_CAST")
        val txTags = values[1] as List<TransactionTagEntity>
        val filter = values[2] as TransactionFilterState
        val activeQuery = values[3] as String
        @Suppress("UNCHECKED_CAST")
        val cats = values[4] as List<CategoryEntity>
        @Suppress("UNCHECKED_CAST")
        val accs = values[5] as List<AccountWithBalance>
        val prefs = values[6] as UserPrefsSnapshot

        val catNames = cats.associate { it.id to it.name }
        val accNames = accs.associate { it.account.id to it.account.name }
        val childToParent = cats.filter { it.parentId != null }.associate { it.id to it.parentId!! }
        val txIdsWithTag = if (filter.tagId != null) {
            txTags.filter { it.tagId == filter.tagId }.map { it.transactionId }.toSet()
        } else null

        val monthBounds = filter.monthPeriod?.let {
            DateTimeUtil.cycleRangeUtcIso(it, prefs.billingCycleStartDay)
        }
        val q = activeQuery.trim().lowercase()

        val filtered = txs.filter { tx ->
            if (monthBounds != null && (tx.occurredAt < monthBounds.first || tx.occurredAt > monthBounds.second)) {
                return@filter false
            }
            if (filter.type != null && tx.type != filter.type) return@filter false
            if (filter.accountId != null && tx.accountId != filter.accountId && tx.toAccountId != filter.accountId) {
                return@filter false
            }
            if (filter.categoryId != null) {
                val matchesDirect = tx.categoryId == filter.categoryId
                val matchesParent = tx.categoryId != null && childToParent[tx.categoryId] == filter.categoryId
                if (!matchesDirect && !matchesParent) return@filter false
            }
            if (txIdsWithTag != null && tx.id !in txIdsWithTag) return@filter false
            if (filter.source != null && tx.source != filter.source) return@filter false
            if (filter.paymentChannel != null && tx.paymentChannel != filter.paymentChannel) return@filter false
            if (q.isNotEmpty()) {
                val merchantMatch = tx.merchant?.lowercase()?.contains(q) == true
                val noteMatch = tx.note?.lowercase()?.contains(q) == true
                val catMatch = tx.categoryId?.let { catNames[it]?.lowercase()?.contains(q) == true } == true
                val accMatch = accNames[tx.accountId]?.lowercase()?.contains(q) == true
                val amountMatch = MoneyUtil.centsToPlainYuan(tx.amount).contains(q)
                if (!merchantMatch && !noteMatch && !catMatch && !accMatch && !amountMatch) return@filter false
            }
            true
        }
        if (filter.sortByAmountDesc) filtered.sortedByDescending { it.amount } else filtered
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _lastDeletedTxId = MutableStateFlow<String?>(null)
    val lastDeletedTxId: StateFlow<String?> = _lastDeletedTxId.asStateFlow()

    private val _pendingImageDraft = MutableStateFlow<SharedImageDraft?>(null)
    val pendingImageDraft: StateFlow<SharedImageDraft?> = _pendingImageDraft.asStateFlow()

    fun setPendingImageDraft(draft: SharedImageDraft?) {
        _pendingImageDraft.value = draft
    }

    fun consumePendingImageDraft(): SharedImageDraft? {
        val current = _pendingImageDraft.value
        _pendingImageDraft.value = null
        return current
    }

    fun setSelectedMonth(period: String) {
        _selectedMonthOverride.value = period
    }

    fun shiftSelectedMonth(delta: Int) {
        val current = _selectedMonthOverride.value
            ?: DateTimeUtil.currentCyclePeriod(prefsState.value.billingCycleStartDay)
        _selectedMonthOverride.value = DateTimeUtil.shiftMonthPeriod(current, delta)
    }

    fun updateFilter(transform: (TransactionFilterState) -> TransactionFilterState) {
        val before = _filterState.value.monthPeriod
        _filterState.update(transform)
        if (_filterState.value.monthPeriod != before) {
            filterMonthManuallySet = true
        }
    }

    fun resetFilters() {
        _filterState.value = TransactionFilterState(
            monthPeriod = DateTimeUtil.currentCyclePeriod(prefsState.value.billingCycleStartDay),
        )
    }

    suspend fun loadTransactionForEdit(txId: String): LoadedTransactionEdit? {
        val tx = repository.getTransactionById(txId) ?: return null
        val tagIds = repository.getTagIdsForTransaction(txId)
        val atts = repository.getAttachmentsForTransaction(txId)
        return LoadedTransactionEdit(tx, tagIds, atts)
    }

    suspend fun loadCandidate(candidateId: String): CandidateBillEntity? =
        repository.getCandidateById(candidateId)

    suspend fun suggestMerchantRule(merchant: String?) = repository.findMerchantRule(merchant)

    suspend fun saveTransaction(
        existingId: String?,
        type: String,
        amountCents: Long,
        accountId: String,
        toAccountId: String?,
        categoryId: String?,
        occurredAtUtc: String,
        merchant: String?,
        note: String?,
        source: String,
        paymentChannel: String? = null,
        candidateId: String?,
        tagIds: List<String>,
        attachments: List<AttachmentEntity>,
    ): String {
        val txId = repository.saveTransaction(
            existingId = existingId,
            type = type,
            amountCents = amountCents,
            accountId = accountId,
            toAccountId = toAccountId,
            categoryId = categoryId,
            occurredAtUtc = occurredAtUtc,
            merchant = merchant,
            note = note,
            source = source,
            paymentChannel = paymentChannel,
            candidateId = candidateId,
            tagIds = tagIds,
            attachments = attachments,
        )
        if (candidateId != null) {
            val cand = repository.getCandidateById(candidateId)
            if (cand != null && cand.status != CandidateStatus.CONFIRMED) {
                repository.insertCandidate(
                    cand.copy(
                        status = CandidateStatus.CONFIRMED,
                        transactionId = txId,
                        updatedAt = DateTimeUtil.nowUtcIso(),
                    ),
                )
            }
        }
        return txId
    }

    fun deleteTransaction(txId: String) {
        viewModelScope.launch {
            repository.softDeleteTransaction(txId)
            _lastDeletedTxId.value = txId
        }
    }

    fun restoreLastDeletedTransaction() {
        val id = _lastDeletedTxId.value ?: return
        _lastDeletedTxId.value = null
        viewModelScope.launch {
            repository.restoreTransaction(id)
        }
    }

    fun restoreTransaction(txId: String) {
        viewModelScope.launch {
            repository.restoreTransaction(txId)
        }
    }

    suspend fun getAlreadyRefundedCents(originalTxId: String): Long =
        repository.getAlreadyRefundedCents(originalTxId)

    fun recordRefund(
        originalTx: TransactionEntity,
        refundAmountCents: Long,
        receiveAccountId: String,
        note: String? = null,
        onDone: (String) -> Unit = {},
    ) {
        viewModelScope.launch {
            val refundId = repository.recordRefund(
                originalTx = originalTx,
                refundAmountCents = refundAmountCents,
                receiveAccountId = receiveAccountId,
                note = note,
            )
            onDone(refundId)
        }
    }

    fun batchUpdateCategory(txIds: List<String>, categoryId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.batchUpdateCategory(txIds, categoryId)
            onDone()
        }
    }

    fun batchAddTag(txIds: List<String>, tagId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.batchAddTag(txIds, tagId)
            onDone()
        }
    }

    fun batchDeleteTransactions(txIds: List<String>, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.batchSoftDeleteTransactions(txIds)
            onDone()
        }
    }

    // Accounts
    fun saveAccount(
        existing: AccountEntity?,
        name: String,
        type: String,
        initialBalanceCents: Long,
        includeInAssets: Boolean,
        billingDay: Int? = existing?.billingDay,
        repaymentDay: Int? = existing?.repaymentDay,
    ) {
        viewModelScope.launch {
            val now = DateTimeUtil.nowUtcIso()
            val entity = existing?.copy(
                name = name.trim(),
                type = type,
                initialBalance = initialBalanceCents,
                includeInAssets = includeInAssets,
                billingDay = billingDay,
                repaymentDay = repaymentDay,
                updatedAt = now,
            ) ?: AccountEntity(
                id = UuidV7.generate(),
                name = name.trim(),
                type = type,
                initialBalance = initialBalanceCents,
                includeInAssets = includeInAssets,
                billingDay = billingDay,
                repaymentDay = repaymentDay,
                sortOrder = accountsWithBalance.value.size + 1,
                createdAt = now,
                updatedAt = now,
            )
            repository.upsertAccount(entity)
        }
    }

    fun toggleArchiveAccount(accountId: String, archived: Boolean) {
        viewModelScope.launch {
            repository.toggleArchiveAccount(accountId, archived)
        }
    }

    // Categories & Tags
    fun saveCategory(
        existing: CategoryEntity?,
        name: String,
        parentId: String?,
        type: String,
        icon: String,
        color: String,
    ) {
        viewModelScope.launch {
            val now = DateTimeUtil.nowUtcIso()
            val entity = existing?.copy(
                name = name.trim(),
                parentId = parentId,
                type = type,
                icon = icon,
                color = color,
                updatedAt = now,
            ) ?: CategoryEntity(
                id = UuidV7.generate(),
                name = name.trim(),
                parentId = parentId,
                type = type,
                icon = icon,
                color = color,
                sortOrder = categories.value.size + 1,
                createdAt = now,
                updatedAt = now,
            )
            repository.upsertCategory(entity)
        }
    }

    suspend fun deleteCategory(categoryId: String): CategoryDeleteResult =
        repository.deleteCategorySafely(categoryId)

    suspend fun expandMissingDefaultCategories(): Int =
        repository.expandMissingDefaultCategories()

    fun migrateAndDeleteCategory(fromId: String, toId: String) {
        viewModelScope.launch {
            repository.migrateAndDeleteCategory(fromId, toId)
        }
    }

    fun saveTag(existing: TagEntity?, name: String, color: String) {
        viewModelScope.launch {
            val now = DateTimeUtil.nowUtcIso()
            val entity = existing?.copy(name = name.trim(), color = color, updatedAt = now)
                ?: TagEntity(UuidV7.generate(), name.trim(), color, now, now)
            repository.upsertTag(entity)
        }
    }

    fun deleteTag(tag: TagEntity) {
        viewModelScope.launch { repository.softDeleteTag(tag) }
    }

    // Budgets
    fun saveBudget(period: String, categoryId: String?, amountCents: Long) {
        viewModelScope.launch {
            repository.upsertBudget(period, categoryId, amountCents)
        }
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch { repository.deleteBudget(budgetId) }
    }

    // Recurring Bills
    fun saveRecurringBill(
        existing: RecurringBillEntity?,
        name: String,
        type: String,
        amountCents: Long,
        accountId: String,
        toAccountId: String?,
        categoryId: String?,
        rule: String,
        intervalDays: Int,
        nextDueAtUtc: String,
        remindDays: Int,
        enabled: Boolean,
    ) {
        viewModelScope.launch {
            val now = DateTimeUtil.nowUtcIso()
            val entity = existing?.copy(
                name = name.trim(),
                type = type,
                amount = amountCents,
                accountId = accountId,
                toAccountId = toAccountId,
                categoryId = categoryId,
                rule = rule,
                intervalDays = intervalDays,
                nextDueAt = nextDueAtUtc,
                remindDays = remindDays,
                enabled = enabled,
                updatedAt = now,
            ) ?: RecurringBillEntity(
                id = UuidV7.generate(),
                name = name.trim(),
                type = type,
                amount = amountCents,
                accountId = accountId,
                toAccountId = toAccountId,
                categoryId = categoryId,
                rule = rule,
                intervalDays = intervalDays,
                nextDueAt = nextDueAtUtc,
                remindDays = remindDays,
                enabled = enabled,
                createdAt = now,
                updatedAt = now,
            )
            repository.upsertRecurringBill(entity)
        }
    }

    fun toggleRecurringBill(bill: RecurringBillEntity, enabled: Boolean) {
        viewModelScope.launch { repository.upsertRecurringBill(bill.copy(enabled = enabled)) }
    }

    fun confirmRecurringBill(billId: String, overrideAmountCents: Long? = null, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.confirmRecurringBill(billId, overrideAmountCents)
            onDone()
        }
    }

    fun skipRecurringBill(billId: String) {
        viewModelScope.launch { repository.skipRecurringBill(billId) }
    }

    fun deleteRecurringBill(billId: String) {
        viewModelScope.launch { repository.softDeleteRecurringBill(billId) }
    }

    // Candidates & Auto-Capture
    suspend fun ingestManualBillText(rawText: String, source: String = TxSource.SHARE_TEXT): CandidateBillEntity? {
        val text = rawText.trim()
        if (text.isBlank()) return null
        val ruleSet = DefaultParsingRules.fromJson(prefsState.value.parsingRulesJson)
        val outcome = BillParserEngine.parse(text, null, ruleSet)
        val effectiveOutcome = if (outcome is ParseOutcome.Irrelevant) {
            ParseOutcome.Failed("未匹配到账单格式，可手动补录金额与分类", null)
        } else outcome

        val deviceId = repository.getOrCreateDeviceId()
        val candidate = BillParserEngine.buildCandidateEntity(
            rawText = text,
            source = source,
            packageName = null,
            deviceId = deviceId,
            outcome = effectiveOutcome,
        ) ?: return null

        val amount = candidate.parsedAmount
        if (amount != null) {
            val dup = repository.findDuplicateCandidate(source, amount, candidate.parsedTime, candidate.parsedMerchant)
            if (dup != null) return dup
        }
        repository.insertCandidate(candidate)
        return candidate
    }

    fun confirmCandidateQuick(
        candidate: CandidateBillEntity,
        type: String,
        amountCents: Long,
        accountId: String,
        categoryId: String?,
        merchant: String?,
        note: String?,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            repository.confirmCandidate(
                candidateId = candidate.id,
                type = type,
                amountCents = amountCents,
                accountId = accountId,
                toAccountId = null,
                categoryId = categoryId,
                merchant = merchant,
                note = note,
            )
            onDone()
        }
    }

    fun ignoreCandidate(candidateId: String) {
        viewModelScope.launch { repository.ignoreCandidate(candidateId) }
    }

    fun quickConfirmCandidateAuto(candidate: CandidateBillEntity, onDone: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val txId = repository.quickConfirmCandidateAuto(candidate)
            onDone(txId)
        }
    }

    fun quickConfirmAllPendingCandidates(onDone: (Int) -> Unit = {}) {
        if (!bulkConfirmRunning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val pending = candidates.value.filter { it.status == CandidateStatus.PENDING && (it.parsedAmount ?: 0L) > 0L }
                var count = 0
                pending.forEach { cand ->
                    if (repository.quickConfirmCandidateAuto(cand) != null) {
                        count++
                    }
                }
                onDone(count)
            } finally {
                bulkConfirmRunning.set(false)
            }
        }
    }

    fun getParsingRuleSet(): ParsingRuleSet = parsingRuleSet.value

    fun toggleParsingRule(ruleId: String, enabled: Boolean) {
        viewModelScope.launch {
            val current = getParsingRuleSet()
            val updated = current.copy(
                rules = current.rules.map { if (it.id == ruleId) it.copy(enabled = enabled) else it },
            )
            preferences.setParsingRulesJson(DefaultParsingRules.toJson(updated))
        }
    }

    fun testParseText(text: String): ParseOutcome {
        return BillParserEngine.parse(text, null, getParsingRuleSet())
    }

    fun addCustomParsingRule(rule: ParsingRule) {
        viewModelScope.launch {
            val current = getParsingRuleSet()
            val updated = current.copy(
                rules = current.rules.filterNot { it.id == rule.id } + rule,
            )
            preferences.setParsingRulesJson(DefaultParsingRules.toJson(updated))
        }
    }

    fun deleteParsingRule(ruleId: String) {
        viewModelScope.launch {
            val current = getParsingRuleSet()
            val updated = current.copy(
                rules = current.rules.filterNot { it.id == ruleId },
            )
            preferences.setParsingRulesJson(DefaultParsingRules.toJson(updated))
        }
    }

    // Merchant rules
    fun saveMerchantRule(
        existing: MerchantRuleEntity?,
        merchantKey: String,
        categoryId: String,
        accountId: String,
    ) {
        viewModelScope.launch {
            val now = DateTimeUtil.nowUtcIso()
            val entity = existing?.copy(
                merchantKey = merchantKey.trim(),
                categoryId = categoryId,
                accountId = accountId,
                updatedAt = now,
                deletedAt = null,
            ) ?: MerchantRuleEntity(
                id = UuidV7.generate(),
                merchantKey = merchantKey.trim(),
                categoryId = categoryId,
                accountId = accountId,
                hitCount = 1,
                createdAt = now,
                updatedAt = now,
            )
            repository.upsertMerchantRule(entity)
        }
    }

    fun deleteMerchantRule(id: String) {
        viewModelScope.launch { repository.softDeleteMerchantRule(id) }
    }

    // Savings Goals
    fun saveSavingsGoal(
        existing: SavingsGoalEntity?,
        name: String,
        targetAmountCents: Long,
        savedAmountCents: Long,
        deadlineUtc: String?,
        color: String,
        accountId: String? = existing?.accountId,
    ) {
        viewModelScope.launch {
            val now = DateTimeUtil.nowUtcIso()
            val entity = existing?.copy(
                name = name.trim(),
                targetAmount = targetAmountCents,
                savedAmount = savedAmountCents,
                deadlineUtc = deadlineUtc,
                color = color,
                accountId = accountId,
                completed = savedAmountCents >= targetAmountCents,
                updatedAt = now,
                deletedAt = null,
            ) ?: SavingsGoalEntity(
                id = UuidV7.generate(),
                name = name.trim(),
                targetAmount = targetAmountCents,
                savedAmount = savedAmountCents,
                accountId = accountId,
                deadlineUtc = deadlineUtc,
                color = color,
                completed = savedAmountCents >= targetAmountCents,
                createdAt = now,
                updatedAt = now,
            )
            repository.upsertSavingsGoal(entity)
        }
    }

    fun deleteSavingsGoal(id: String) {
        viewModelScope.launch { repository.softDeleteSavingsGoal(id) }
    }

    fun contributeSavingsGoal(goalId: String, deltaCents: Long) {
        viewModelScope.launch { repository.contributeSavingsGoal(goalId, deltaCents) }
    }

    // Quick Templates & Reimbursement
    fun logQuickTemplate(template: QuickTemplateEntity, onDone: (String) -> Unit = {}) {
        viewModelScope.launch {
            val txId = repository.logQuickTemplate(template)
            onDone(txId)
        }
    }

    fun saveQuickTemplate(
        existing: QuickTemplateEntity?,
        name: String,
        type: String,
        amountCents: Long,
        accountId: String,
        toAccountId: String?,
        categoryId: String?,
        merchant: String?,
        note: String?,
    ) {
        viewModelScope.launch {
            val now = DateTimeUtil.nowUtcIso()
            val entity = existing?.copy(
                name = name.trim(),
                type = type,
                amount = amountCents,
                accountId = accountId,
                toAccountId = toAccountId,
                categoryId = categoryId,
                merchant = merchant,
                note = note,
                updatedAt = now,
            ) ?: QuickTemplateEntity(
                id = UuidV7.generate(),
                name = name.trim(),
                type = type,
                amount = amountCents,
                accountId = accountId,
                toAccountId = toAccountId,
                categoryId = categoryId,
                merchant = merchant,
                note = note,
                useCount = 0,
                sortOrder = quickTemplates.value.size + 1,
                createdAt = now,
                updatedAt = now,
            )
            repository.saveQuickTemplate(entity)
        }
    }

    fun deleteQuickTemplate(id: String) {
        viewModelScope.launch {
            repository.softDeleteQuickTemplate(id)
        }
    }

    fun markReimbursed(tx: TransactionEntity, receiveAccountId: String, onDone: (String) -> Unit = {}) {
        viewModelScope.launch {
            val incomeId = repository.markReimbursed(tx, receiveAccountId)
            onDone(incomeId)
        }
    }

    // Preferences & Security
    fun setDefaultAccountId(id: String) = viewModelScope.launch { preferences.setDefaultAccountId(id) }
    fun setDefaultExpenseCategoryId(id: String) = viewModelScope.launch { preferences.setDefaultExpenseCategoryId(id) }
    fun setCurrencySymbol(symbol: String) = viewModelScope.launch { preferences.setCurrencySymbol(symbol) }
    fun setBudgetAlertsEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setBudgetAlertsEnabled(enabled) }
    fun setNotificationCaptureEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setNotificationCaptureEnabled(enabled) }
    fun setSmsCaptureEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setSmsCaptureEnabled(enabled) }
    fun setDarkThemeMode(mode: String) = viewModelScope.launch { preferences.setDarkThemeMode(mode) }
    fun setLaunchToAddMode(enabled: Boolean) = viewModelScope.launch { preferences.setLaunchToAddMode(enabled) }
    fun setHideAmounts(hidden: Boolean) = viewModelScope.launch { preferences.setHideAmounts(hidden) }
    fun setOcrMode(mode: String) = viewModelScope.launch { preferences.setOcrMode(mode) }

    fun setBillingCycleStartDay(day: Int) {
        viewModelScope.launch {
            preferences.setBillingCycleStartDay(day)
            val newCycle = DateTimeUtil.currentCyclePeriod(day)
            _selectedMonthOverride.value = null
            _filterState.update { it.copy(monthPeriod = newCycle) }
        }
    }

    fun saveWebdavConfig(url: String, username: String, password: String) {
        viewModelScope.launch {
            preferences.setWebdavConfig(url, username, password)
        }
    }

    fun setupPinLock(pin: String, enableBiometric: Boolean) {
        viewModelScope.launch {
            val salt = SecurityUtil.generateSalt()
            val hash = SecurityUtil.hashPin(pin, salt)
            preferences.setAppLock(enabled = true, biometric = enableBiometric, pinHash = hash, pinSalt = salt)
        }
    }

    fun toggleBiometric(enabled: Boolean) {
        viewModelScope.launch { preferences.setBiometricEnabled(enabled) }
    }

    fun disableAppLock() {
        viewModelScope.launch { preferences.disableAppLock() }
    }

    fun verifyPin(pin: String): Boolean {
        val snap = prefsState.value
        return SecurityUtil.verifyPin(pin, snap.pinSalt, snap.pinHash)
    }

    suspend fun getStorageStats() = withContext(Dispatchers.IO) { repository.getStorageStats() }
    suspend fun cleanupOrphanedFiles(): Int = withContext(Dispatchers.IO) { repository.cleanupOrphanedFiles() }

    fun clearAllData(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.clearAllUserData()
            onDone()
        }
    }

    // Backup & Import/Export & Snapshots & WebDAV
    suspend fun exportJsonString(): String = backupService.exportJson()
    suspend fun exportZipToStream(outputStream: OutputStream): Int =
        backupService.exportZipToStream(outputStream)
    fun previewZipImport(inputStream: InputStream): Result<JsonImportPreview> =
        backupService.parseZipPreview(inputStream)
    suspend fun applyZipImport(inputStream: InputStream, mode: ImportConflictMode): Int =
        backupService.applyZipImport(inputStream, mode, container.attachmentsDir)
    fun previewJsonImport(json: String): Result<JsonImportPreview> = backupService.parseJsonPreview(json)
    suspend fun applyJsonImport(preview: JsonImportPreview, mode: ImportConflictMode) =
        backupService.applyJsonImport(preview.envelope, mode)

    suspend fun exportCsvString(): String = backupService.exportCsvWithBom()
    suspend fun exportFilteredCsvString(): String {
        val ids = filteredTransactions.value.map { it.id }.toSet()
        return backupService.exportFilteredCsvWithBom(ids)
    }
    fun previewCsvImport(rawCsv: String, templateHint: CsvTemplateType?): CsvImportPreview =
        backupService.parseCsvPreview(rawCsv, templateHint)

    suspend fun applyCsvImport(preview: CsvImportPreview): Int =
        backupService.applyCsvImport(preview.validRows)

    suspend fun applyCsvImportWithStats(preview: CsvImportPreview): CsvImportResult =
        backupService.applyCsvImportWithStats(preview.validRows)

    suspend fun listLocalSnapshots(): List<SnapshotFileInfo> = snapshotService.listLocalSnapshots()

    suspend fun createLocalSnapshot(): SnapshotFileInfo {
        val json = backupService.exportJson()
        return snapshotService.writeLocalSnapshot(json, timestamped = true, maxToKeep = 7)
    }

    suspend fun readLocalSnapshot(filePath: String): String = snapshotService.readSnapshot(filePath)

    suspend fun uploadBackupToWebdav(url: String, username: String, password: String): Result<String> {
        val json = backupService.exportJson()
        return snapshotService.uploadBackup(url, username, password, json)
    }

    suspend fun downloadBackupFromWebdav(url: String, username: String, password: String): Result<JsonImportPreview> {
        return snapshotService.downloadBackup(url, username, password)
            .mapCatching { json -> backupService.parseJsonPreview(json).getOrThrow() }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LedgerViewModel(container) as T
        }
    }
}

data class LoadedTransactionEdit(
    val transaction: TransactionEntity,
    val tagIds: List<String>,
    val attachments: List<AttachmentEntity>,
)
