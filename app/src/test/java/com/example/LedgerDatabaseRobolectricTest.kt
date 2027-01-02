package com.example

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.DateTimeUtil
import com.example.core.ImageStorageHelper
import com.example.core.SecretBox
import com.example.core.UuidV7
import com.example.data.backup.BackupService
import com.example.data.backup.ImportConflictMode
import com.example.data.backup.SnapshotAndWebDavService
import com.example.data.db.AccountEntity
import com.example.data.db.AccountType
import com.example.data.db.AttachmentEntity
import com.example.data.db.CandidateBillEntity
import com.example.data.db.CandidateStatus
import com.example.data.db.LedgerDatabase
import com.example.data.db.MerchantRuleEntity
import com.example.data.db.PaymentChannel
import com.example.data.db.SavingsGoalEntity
import com.example.data.db.SyncOpEntity
import com.example.data.db.TxSource
import com.example.data.db.TxType
import com.example.data.prefs.UserPreferences
import com.example.data.repo.LedgerRepository
import java.io.File
import java.nio.charset.Charset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LedgerDatabaseRobolectricTest {
    private lateinit var context: Context
    private lateinit var db: LedgerDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var backupService: BackupService

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = LedgerDatabase.createInMemory(context)
        repo = LedgerRepository(context, db, UserPreferences(context))
        backupService = BackupService(db, repo)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `transfer and credit card repayment update balances without inflating expense stats`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val debit = AccountEntity(
            id = UuidV7.generate(),
            name = "测试储蓄卡",
            type = AccountType.DEBIT_CARD,
            initialBalance = 100_000L, // 1000.00
            createdAt = now,
            updatedAt = now,
        )
        val credit = AccountEntity(
            id = UuidV7.generate(),
            name = "测试信用卡",
            type = AccountType.CREDIT_CARD,
            initialBalance = 0L,
            createdAt = now,
            updatedAt = now,
        )
        repo.upsertAccount(debit)
        repo.upsertAccount(credit)

        val expenseCat = repo.categoriesFlow.first().first { it.type == TxType.EXPENSE }

        // Spend 200.00 on credit card
        repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 20_000L,
            accountId = credit.id,
            toAccountId = null,
            categoryId = expenseCat.id,
            occurredAtUtc = now,
            merchant = "超市",
            note = null,
        )

        // Repay 150.00 from debit card to credit card (transfer)
        repo.saveTransaction(
            type = TxType.TRANSFER,
            amountCents = 15_000L,
            accountId = debit.id,
            toAccountId = credit.id,
            categoryId = null,
            occurredAtUtc = now,
            merchant = null,
            note = "信用卡还款",
        )

        val balances = repo.accountsWithBalanceFlow.first().associateBy { it.account.id }
        assertEquals(85_000L, balances[debit.id]?.currentBalance) // 1000 - 150 = 850
        assertEquals(-5_000L, balances[credit.id]?.currentBalance) // 0 - 200 + 150 = -50

        val allTxs = repo.allTransactionsFlow.first()
        val totalExpense = allTxs.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
        assertEquals(20_000L, totalExpense)
    }

    @Test
    fun `candidate deduplication catches duplicate amount within 5 minutes`() = runTest {
        repo.ensureInitialized()
        val t0 = 1_750_000_000_000L
        val iso0 = DateTimeUtil.formatUtcIso(t0)
        val iso2Min = DateTimeUtil.formatUtcIso(t0 + 2 * 60_000L)
        val iso8Min = DateTimeUtil.formatUtcIso(t0 + 8 * 60_000L)

        val cand = CandidateBillEntity(
            id = UuidV7.generate(t0),
            rawText = "微信支付 38.50元",
            source = TxSource.NOTIFICATION,
            parsedAmount = 3850L,
            parsedTime = iso0,
            status = CandidateStatus.PENDING,
            deviceId = "dev-1",
            createdAt = iso0,
            updatedAt = iso0,
        )
        repo.insertCandidate(cand)

        assertNotNull(repo.findDuplicateCandidate(TxSource.NOTIFICATION, 3850L, iso2Min))
        assertNull(repo.findDuplicateCandidate(TxSource.NOTIFICATION, 3850L, iso8Min))
        assertNull(repo.findDuplicateCandidate(TxSource.NOTIFICATION, 4000L, iso2Min))
    }

    @Test
    fun `json full backup and csv export import round-trip preserve data and soft deletes`() = runTest {
        repo.ensureInitialized()
        val accounts = repo.accountsWithBalanceFlow.first()
        val cats = repo.categoriesFlow.first()
        val accId = accounts.first().account.id
        val catId = cats.first { it.type == TxType.EXPENSE }.id

        val activeId = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 4250L,
            accountId = accId,
            toAccountId = null,
            categoryId = catId,
            occurredAtUtc = DateTimeUtil.nowUtcIso(),
            merchant = "瑞幸咖啡",
            note = "拿铁",
        )
        val deletedId = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 9900L,
            accountId = accId,
            toAccountId = null,
            categoryId = catId,
            occurredAtUtc = DateTimeUtil.nowUtcIso(),
            merchant = "误记商家",
            note = null,
        )
        repo.softDeleteTransaction(deletedId)

        // Export JSON & CSV
        val json = backupService.exportJson()
        val csv = backupService.exportCsvWithBom()
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("瑞幸咖啡"))

        // Clear DB and restore JSON
        repo.clearAllUserData()
        val preview = backupService.parseJsonPreview(json).getOrThrow()
        backupService.applyJsonImport(preview.envelope, ImportConflictMode.OVERWRITE)

        val restoredActive = repo.allTransactionsFlow.first()
        assertEquals(1, restoredActive.size)
        assertEquals(activeId, restoredActive.first().id)
        assertEquals(4250L, restoredActive.first().amount)

        val allRaw = db.transactionDao().getAllIncludingDeleted()
        val restoredDeleted = allRaw.find { it.id == deletedId }
        assertNotNull(restoredDeleted?.deletedAt)

        // CSV import over already restored data is deduplicated
        val csvPreview = backupService.parseCsvPreview(csv)
        assertEquals(1, csvPreview.validRows.size)
        assertEquals(0, csvPreview.errors.size)
        val dedupStats = backupService.applyCsvImportWithStats(csvPreview.validRows)
        assertEquals(0, dedupStats.importedCount)
        assertEquals(1, dedupStats.skippedDuplicateCount)
        assertEquals(1, repo.allTransactionsFlow.first().size)

        // CSV import into clean DB inserts the row cleanly
        repo.clearAllUserData()
        val imported = backupService.applyCsvImport(csvPreview.validRows)
        assertEquals(1, imported)
        assertEquals(1, repo.allTransactionsFlow.first().size)
    }

    @Test
    fun `quick template 1-tap logging increments useCount and survives json v2 backup`() = runTest {
        repo.ensureInitialized()
        val templates = repo.quickTemplatesFlow.first()
        assertTrue(templates.isNotEmpty())
        val firstTpl = templates.first()

        val txId = repo.logQuickTemplate(firstTpl)
        val createdTx = repo.getTransactionById(txId)
        assertNotNull(createdTx)
        assertEquals(firstTpl.amount, createdTx?.amount)

        val updatedTpl = repo.quickTemplatesFlow.first().first { it.id == firstTpl.id }
        assertEquals(firstTpl.useCount + 1, updatedTpl.useCount)

        val json = backupService.exportJson()
        repo.clearAllUserData()
        val preview = backupService.parseJsonPreview(json).getOrThrow()
        assertEquals(4, preview.envelope.schema_version)
        assertTrue(preview.envelope.quick_templates.isNotEmpty())
        backupService.applyJsonImport(preview.envelope, ImportConflictMode.OVERWRITE)

        val restoredTpl = repo.quickTemplatesFlow.first().first { it.id == firstTpl.id }
        assertEquals(updatedTpl.useCount, restoredTpl.useCount)
    }

    @Test
    fun `markReimbursed creates offsetting refund transaction and clears reimbursable tag`() = runTest {
        repo.ensureInitialized()
        val acc = repo.accountsWithBalanceFlow.first().first().account
        val expCat = repo.categoriesFlow.first().first { it.type == TxType.EXPENSE }
        val reimbTag = repo.tagsFlow.first().first { it.name.contains("报销") }

        val txId = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 12_800L,
            accountId = acc.id,
            toAccountId = null,
            categoryId = expCat.id,
            occurredAtUtc = DateTimeUtil.nowUtcIso(),
            merchant = "打车报销",
            note = "出差交通",
            tagIds = listOf(reimbTag.id),
        )
        assertTrue(repo.getTagIdsForTransaction(txId).contains(reimbTag.id))

        val expenseTx = repo.getTransactionById(txId)!!
        val offsetId = repo.markReimbursed(expenseTx, acc.id)
        val offsetTx = repo.getTransactionById(offsetId)
        assertNotNull(offsetTx)
        assertEquals(TxType.REFUND, offsetTx?.type)
        assertEquals(txId, offsetTx?.refundedTxId)
        assertEquals(expCat.id, offsetTx?.categoryId)
        assertEquals(12_800L, offsetTx?.amount)
        assertTrue(!repo.getTagIdsForTransaction(txId).contains(reimbTag.id))
    }

    @Test
    fun `recordRefund credits account balance and offsets category budget without inflating income`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val period = DateTimeUtil.currentCyclePeriod(1)
        val acc = repo.accountsWithBalanceFlow.first().first().account
        val initialBal = repo.accountsWithBalanceFlow.first().first { it.account.id == acc.id }.currentBalance
        val expCat = repo.categoriesFlow.first().first { it.type == TxType.EXPENSE }

        repo.upsertBudget(
            period = period,
            categoryId = expCat.id,
            amountCents = 50_000L,
        )

        val origId = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 20_000L,
            accountId = acc.id,
            toAccountId = null,
            categoryId = expCat.id,
            occurredAtUtc = now,
            merchant = "电商购物",
            note = "外套",
        )
        val origTx = repo.getTransactionById(origId)!!

        // Partial refund 80.00 yuan
        val refundId = repo.recordRefund(origTx, 8_000L, acc.id, "部分退货")
        val refundTx = repo.getTransactionById(refundId)!!
        assertEquals(TxType.REFUND, refundTx.type)
        assertEquals(origId, refundTx.refundedTxId)
        assertEquals(8_000L, repo.getAlreadyRefundedCents(origId))

        // Balance: initial - 200 + 80 = initial - 120
        val newBal = repo.accountsWithBalanceFlow.first().first { it.account.id == acc.id }.currentBalance
        assertEquals(initialBal - 12_000L, newBal)

        // Budget spent should be net 120.00, not 200.00
        val budgetStatus = repo.observeBudgetsWithStatus(period, 1).first().first()
        assertEquals(12_000L, budgetStatus.spent)

        // Income remains 0
        val totalIncome = repo.allTransactionsFlow.first().filter { it.type == TxType.INCOME }.sumOf { it.amount }
        assertEquals(0L, totalIncome)
    }

    @Test
    fun `alipay gb18030 csv filters closed rows and deduplicates re-imports`() = runTest {
        repo.ensureInitialized()
        val alipayCsv = """
            ---------------------------------支付宝交易记录明细查询---------------------------------
            交易时间,交易分类,交易对方,对方账号,商品说明,收/支,金额,收/付款方式,交易状态,交易订单号,商家订单号,备注
            2026-03-15 12:30:00,餐饮美食,瑞幸咖啡,luckin@test.com,生椰拿铁,支出,¥19.90,余额宝,交易成功,ORD001,M001,午后咖啡
            2026-03-15 12:35:00,日用百货,淘宝商户,tb@test.com,未付款订单,支出,99.00,余额宝,交易关闭,ORD002,M002,取消
            ------------------------------------------------------------------------------------
        """.trimIndent()
        val gbBytes = alipayCsv.toByteArray(Charset.forName("GB18030"))
        val decoded = BackupService.decodeCsvBytes(gbBytes)
        val preview = backupService.parseCsvPreview(decoded)

        assertEquals(1, preview.validRows.size)
        assertTrue(preview.skippedCount >= 1)
        assertEquals("瑞幸咖啡", preview.validRows.first().merchant)
        assertEquals(1990L, preview.validRows.first().amountCents)

        val firstImport = backupService.applyCsvImportWithStats(preview.validRows)
        assertEquals(1, firstImport.importedCount)
        assertEquals(0, firstImport.skippedDuplicateCount)

        val secondImport = backupService.applyCsvImportWithStats(preview.validRows)
        assertEquals(0, secondImport.importedCount)
        assertEquals(1, secondImport.skippedDuplicateCount)
    }

    @Test
    fun `savings goals batch operations and credit billing fields survive json v3 backup`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val creditAcc = AccountEntity(
            id = UuidV7.generate(),
            name = "招行信用卡",
            type = AccountType.CREDIT_CARD,
            initialBalance = 0L,
            billingDay = 5,
            repaymentDay = 23,
            createdAt = now,
            updatedAt = now,
        )
        repo.upsertAccount(creditAcc)

        val goal = SavingsGoalEntity(
            id = UuidV7.generate(),
            name = "备用金",
            targetAmount = 100_000L,
            savedAmount = 40_000L,
            deadlineUtc = "2026-12-31",
            color = "#1B5E4A",
            createdAt = now,
            updatedAt = now,
        )
        repo.upsertSavingsGoal(goal)
        repo.contributeSavingsGoal(goal.id, 60_000L)

        val updatedGoal = repo.savingsGoalsFlow.first().first { it.id == goal.id }
        assertEquals(100_000L, updatedGoal.savedAmount)
        assertTrue(updatedGoal.completed)

        val cats = repo.categoriesFlow.first().filter { it.type == TxType.EXPENSE }
        val cat1 = cats[0].id
        val cat2 = cats[1].id
        val tx1 = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 1500L,
            accountId = creditAcc.id,
            toAccountId = null,
            categoryId = cat1,
            occurredAtUtc = now,
            merchant = "商户A",
            note = null,
        )
        val tx2 = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 2500L,
            accountId = creditAcc.id,
            toAccountId = null,
            categoryId = cat1,
            occurredAtUtc = now,
            merchant = "商户B",
            note = null,
        )

        repo.batchUpdateCategory(listOf(tx1, tx2), cat2)
        assertEquals(cat2, repo.getTransactionById(tx1)?.categoryId)
        assertEquals(cat2, repo.getTransactionById(tx2)?.categoryId)

        val json = backupService.exportJson()
        repo.clearAllUserData()
        val preview = backupService.parseJsonPreview(json).getOrThrow()
        assertEquals(4, preview.envelope.schema_version)
        backupService.applyJsonImport(preview.envelope, ImportConflictMode.OVERWRITE)

        val restoredAcc = repo.accountsWithBalanceFlow.first().first { it.account.id == creditAcc.id }.account
        assertEquals(5, restoredAcc.billingDay)
        assertEquals(23, restoredAcc.repaymentDay)
        val restoredGoal = repo.savingsGoalsFlow.first().first { it.id == goal.id }
        assertEquals(100_000L, restoredGoal.savedAmount)
        assertTrue(restoredGoal.completed)

        repo.batchSoftDeleteTransactions(listOf(tx1, tx2))
        assertEquals(0, repo.allTransactionsFlow.first().size)
    }

    @Test
    fun `quickConfirmCandidateAuto uses merchant rule and updates candidate status`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val acc = repo.accountsWithBalanceFlow.first().first().account
        val expCat = repo.categoriesFlow.first().last { it.type == TxType.EXPENSE && it.parentId == null }

        repo.upsertMerchantRule(
            MerchantRuleEntity(
                id = UuidV7.generate(),
                merchantKey = "星巴克",
                categoryId = expCat.id,
                accountId = acc.id,
                hitCount = 2,
                createdAt = now,
                updatedAt = now,
            ),
        )

        val cand = CandidateBillEntity(
            id = UuidV7.generate(),
            rawText = "微信支付：星巴克付款36.00元",
            source = TxSource.NOTIFICATION,
            parsedAmount = 3600L,
            parsedType = TxType.EXPENSE,
            parsedMerchant = "星巴克",
            parsedTime = now,
            status = CandidateStatus.PENDING,
            deviceId = "dev-1",
            createdAt = now,
            updatedAt = now,
        )
        repo.insertCandidate(cand)

        val txId = repo.quickConfirmCandidateAuto(cand)
        assertNotNull(txId)

        val savedTx = repo.getTransactionById(txId!!)
        assertNotNull(savedTx)
        assertEquals(3600L, savedTx?.amount)
        assertEquals(expCat.id, savedTx?.categoryId)
        assertEquals(acc.id, savedTx?.accountId)

        val updatedCand = repo.getCandidateById(cand.id)
        assertEquals(CandidateStatus.CONFIRMED, updatedCand?.status)
        assertEquals(txId, updatedCand?.transactionId)
    }

    @Test
    fun `exportFilteredCsvWithBom exports only specified transaction ids`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val accId = repo.accountsWithBalanceFlow.first().first().account.id
        val catId = repo.categoriesFlow.first().first { it.type == TxType.EXPENSE }.id

        val id1 = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 1800L,
            accountId = accId,
            toAccountId = null,
            categoryId = catId,
            occurredAtUtc = now,
            merchant = "瑞幸咖啡",
            note = "包含",
        )
        repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 5200L,
            accountId = accId,
            toAccountId = null,
            categoryId = catId,
            occurredAtUtc = now,
            merchant = "盒马鲜生",
            note = "排除",
        )

        val filteredCsv = backupService.exportFilteredCsvWithBom(setOf(id1))
        assertTrue(filteredCsv.startsWith("\uFEFF"))
        assertTrue(filteredCsv.contains("瑞幸咖啡"))
        assertTrue(!filteredCsv.contains("盒马鲜生"))
    }

    @Test
    fun `cleanupOrphanedFiles deletes unreferenced attachments and temp files`() = runTest {
        val attDir = File(context.filesDir, "attachments").apply { mkdirs() }
        val camDir = File(context.cacheDir, "camera_tmp").apply { mkdirs() }
        val activeFile = File(attDir, "keep_att.jpg").apply { writeText("keep") }
        val orphanFile = File(attDir, "orphan_att.jpg").apply { writeText("orphan") }
        val tempFile = File(camDir, "cam_tmp.jpg").apply { writeText("tmp") }

        val statsBefore = ImageStorageHelper.calculateStorageStats(context)
        assertTrue(statsBefore.attachmentFileCount >= 2)
        assertTrue(statsBefore.tempCameraBytes > 0L)

        val deletedCount = ImageStorageHelper.cleanupOrphanedFiles(context, setOf(activeFile.absolutePath))
        assertTrue(deletedCount >= 2)
        assertTrue(activeFile.exists())
        assertTrue(!orphanFile.exists())
        assertTrue(!tempFile.exists())
    }

    @Test
    fun `restoreTransaction restores tags and attachments deleted together without resurrecting removed tags`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val accId = repo.accountsWithBalanceFlow.first().first().account.id
        val catId = repo.categoriesFlow.first().first { it.type == TxType.EXPENSE }.id
        val tags = repo.tagsFlow.first()
        val keepTag = tags[0].id
        val removedTag = tags[1].id

        val att = AttachmentEntity(
            id = UuidV7.generate(),
            transactionId = "",
            localPath = "/tmp/receipt.jpg",
            mime = "image/jpeg",
            size = 1024L,
            createdAt = now,
            updatedAt = now,
        )

        val txId = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 3500L,
            accountId = accId,
            toAccountId = null,
            categoryId = catId,
            occurredAtUtc = now,
            merchant = "面馆",
            note = "午餐",
            tagIds = listOf(keepTag, removedTag),
            attachments = listOf(att),
        )

        // Remove removedTag in an earlier edit (different wall-clock timestamp)
        Thread.sleep(10)
        repo.saveTransaction(
            existingId = txId,
            type = TxType.EXPENSE,
            amountCents = 3500L,
            accountId = accId,
            toAccountId = null,
            categoryId = catId,
            occurredAtUtc = now,
            merchant = "面馆",
            note = "午餐",
            tagIds = listOf(keepTag),
            attachments = listOf(att),
        )

        Thread.sleep(10)
        repo.softDeleteTransaction(txId)
        assertTrue(repo.getTagIdsForTransaction(txId).isEmpty())
        assertTrue(repo.getAttachmentsForTransaction(txId).isEmpty())

        repo.restoreTransaction(txId)
        assertNotNull(repo.getTransactionById(txId)?.let { if (it.deletedAt == null) it else null })
        val restoredTags = repo.getTagIdsForTransaction(txId)
        assertEquals(listOf(keepTag), restoredTags)
        assertEquals(1, repo.getAttachmentsForTransaction(txId).size)
        assertEquals(1, db.transactionDao().countAllIncludingDeleted())
    }

    @Test
    fun `csv handles quoted multiline fields formula escaping and merchant aware dedup`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val accId = repo.accountsWithBalanceFlow.first().first().account.id
        val catId = repo.categoriesFlow.first().first { it.type == TxType.EXPENSE }.id

        // Formula prefix neutralization on export
        repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 1000L,
            accountId = accId,
            toAccountId = null,
            categoryId = catId,
            occurredAtUtc = now,
            merchant = "=SUM(A1:A2)",
            note = "line1\nline2",
        )
        val csv = backupService.exportCsvWithBom()
        assertTrue(csv.contains("'=SUM(A1:A2)"))
        assertTrue(csv.contains("\"line1\nline2\""))

        // Multiline quoted CSV parse
        val parsed = backupService.parseCsvPreview(csv)
        assertEquals(1, parsed.validRows.size)
        assertEquals("line1\nline2", parsed.validRows.first().note)

        // Same amount & same minute, different merchants -> both imported
        val twoMerchantsCsv = """
            ID,类型,金额(元),账户,转入账户,分类,时间(本地),时间(UTC),商家,标签,备注,来源
            id1,支出,18.00,微信钱包,,餐饮,2026-03-10 09:00,2026-03-10T01:00:00.000Z,瑞幸咖啡,,早咖啡,手动记账
            id2,支出,18.00,微信钱包,,餐饮,2026-03-10 09:00,2026-03-10T01:00:20.000Z,星巴克,,午咖啡,手动记账
        """.trimIndent()
        val twoPreview = backupService.parseCsvPreview(twoMerchantsCsv)
        assertEquals(2, twoPreview.validRows.size)
        val stats = backupService.applyCsvImportWithStats(twoPreview.validRows)
        assertEquals(2, stats.importedCount)
        assertEquals(0, stats.skippedDuplicateCount)
    }

    @Test
    fun `json merge preserves existing and adds missing sync_ops`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val existingOp = SyncOpEntity("op-1", "transactions", "tx-1", "upsert", "{}", 1L, "dev-1", now)
        val incomingOp = SyncOpEntity("op-2", "transactions", "tx-2", "upsert", "{}", 2L, "dev-2", now)
        db.appMetaDao().upsertSyncOps(listOf(existingOp))

        val baseJson = backupService.exportJson()
        val preview = backupService.parseJsonPreview(baseJson).getOrThrow()
        val envelopeWithNewOp = preview.envelope.copy(sync_ops = listOf(existingOp, incomingOp))

        backupService.applyJsonImport(envelopeWithNewOp, ImportConflictMode.MERGE)
        val allOps = db.appMetaDao().getAllSyncOps()
        assertEquals(listOf("op-1", "op-2"), allOps.map { it.opId })
    }

    @Test
    fun `candidate dedup distinguishes different merchants in same window`() = runTest {
        repo.ensureInitialized()
        val t0 = 1_750_000_000_000L
        val iso0 = DateTimeUtil.formatUtcIso(t0)
        val iso1Min = DateTimeUtil.formatUtcIso(t0 + 60_000L)

        repo.insertCandidate(
            CandidateBillEntity(
                id = UuidV7.generate(t0),
                rawText = "微信支付 瑞幸咖啡 18.00元",
                source = TxSource.NOTIFICATION,
                parsedAmount = 1800L,
                parsedMerchant = "瑞幸咖啡",
                parsedTime = iso0,
                status = CandidateStatus.PENDING,
                deviceId = "dev-1",
                createdAt = iso0,
                updatedAt = iso0,
            ),
        )

        assertNotNull(repo.findDuplicateCandidate(TxSource.NOTIFICATION, 1800L, iso1Min, "瑞幸咖啡"))
        assertNull(repo.findDuplicateCandidate(TxSource.NOTIFICATION, 1800L, iso1Min, "星巴克"))
    }

    @Test
    fun `webdav url validation enforces https for public hosts and allows lan http`() {
        val svc = SnapshotAndWebDavService(context)
        assertEquals(
            "https://dav.jianguoyun.com/dav/qinghe/qinghe_ledger_backup.json",
            svc.normalizeWebDavTargetUrl("https://dav.jianguoyun.com/dav/qinghe/"),
        )
        assertEquals(
            "http://192.168.1.20:5005/backup/qinghe_ledger_backup.json",
            svc.normalizeWebDavTargetUrl("http://192.168.1.20:5005/backup"),
        )
        val publicHttpFailed = runCatching {
            svc.normalizeWebDavTargetUrl("http://example.com/dav/")
        }.isFailure
        assertTrue(publicHttpFailed)
    }

    @Test
    fun `room migrations 1 to 2 and 2 to 3 preserve v1 rows and add new schema`() {
        val dbName = "migration_test_${System.currentTimeMillis()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `accounts` (
                            `id` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `type` TEXT NOT NULL,
                            `initial_balance` INTEGER NOT NULL,
                            `currency` TEXT NOT NULL,
                            `include_in_assets` INTEGER NOT NULL,
                            `archived` INTEGER NOT NULL,
                            `sort_order` INTEGER NOT NULL,
                            `created_at` TEXT NOT NULL,
                            `updated_at` TEXT NOT NULL,
                            `deleted_at` TEXT,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `transactions` (
                            `id` TEXT NOT NULL,
                            `type` TEXT NOT NULL,
                            `amount` INTEGER NOT NULL,
                            `account_id` TEXT NOT NULL,
                            `to_account_id` TEXT,
                            `category_id` TEXT,
                            `occurred_at` TEXT NOT NULL,
                            `merchant` TEXT,
                            `note` TEXT,
                            `source` TEXT NOT NULL,
                            `candidate_id` TEXT,
                            `created_at` TEXT NOT NULL,
                            `updated_at` TEXT NOT NULL,
                            `deleted_at` TEXT,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = factory.create(config)
        try {
            val sdb = helper.writableDatabase
            sdb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `candidate_bills` (
                    `id` TEXT NOT NULL,
                    `raw_text` TEXT NOT NULL,
                    `source` TEXT NOT NULL,
                    `source_package` TEXT,
                    `parsed_type` TEXT NOT NULL,
                    `parsed_amount` INTEGER,
                    `parsed_merchant` TEXT,
                    `parsed_account_hint` TEXT,
                    `parsed_time` TEXT NOT NULL,
                    `confidence` REAL NOT NULL,
                    `status` TEXT NOT NULL,
                    `transaction_id` TEXT,
                    `device_id` TEXT NOT NULL,
                    `fail_reason` TEXT,
                    `created_at` TEXT NOT NULL,
                    `updated_at` TEXT NOT NULL,
                    `deleted_at` TEXT,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            sdb.execSQL(
                "INSERT INTO accounts VALUES ('acc-1', '微信钱包', 'ewallet', 50000, 'CNY', 1, 0, 1, '2026-01-01T00:00:00.000Z', '2026-01-01T00:00:00.000Z', NULL)",
            )
            sdb.execSQL(
                "INSERT INTO transactions VALUES ('tx-1', 'expense', 1200, 'acc-1', NULL, NULL, '2026-01-02T00:00:00.000Z', '咖啡店', '美式', 'manual', NULL, '2026-01-02T00:00:00.000Z', '2026-01-02T00:00:00.000Z', NULL)",
            )

            LedgerDatabase.MIGRATION_1_2.migrate(sdb)
            LedgerDatabase.MIGRATION_2_3.migrate(sdb)
            LedgerDatabase.MIGRATION_3_4.migrate(sdb)

            // Verify new tables exist and are queryable
            sdb.query("SELECT COUNT(*) FROM quick_templates").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            sdb.query("SELECT COUNT(*) FROM savings_goals").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }

            // Verify v1 rows survived and new columns exist with NULL defaults
            sdb.query("SELECT name, billing_day, repayment_day FROM accounts WHERE id = 'acc-1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("微信钱包", c.getString(0))
                assertTrue(c.isNull(1))
                assertTrue(c.isNull(2))
            }
            sdb.query("SELECT amount, refunded_tx_id, payment_channel FROM transactions WHERE id = 'tx-1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1200L, c.getLong(0))
                assertTrue(c.isNull(1))
                assertTrue(c.isNull(2))
            }
            sdb.query("SELECT COUNT(payment_channel) FROM candidate_bills").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `wechat csv separates bound bank card account from wechat_pay channel`() = runTest {
        repo.ensureInitialized()
        val wxCsv = """
            微信支付账单明细
            交易时间,交易类型,交易对方,商品,收/支,金额(元),支付方式,当前状态,交易单号,商户单号,备注
            2026-03-15 12:30:00,商户消费,星巴克,拿铁,支出,¥32.00,招商银行储蓄卡(1234),支付成功,WX001,M001,/
            2026-03-15 12:35:00,商户消费,便利店,矿泉水,支出,¥3.00,零钱,支付成功,WX002,M002,/
        """.trimIndent()
        val preview = backupService.parseCsvPreview(wxCsv)
        assertEquals(2, preview.validRows.size)
        assertEquals("招商银行储蓄卡", preview.validRows[0].accountName)
        assertEquals(PaymentChannel.WECHAT_PAY, preview.validRows[0].paymentChannel)
        assertEquals("微信钱包", preview.validRows[1].accountName)
        assertEquals(PaymentChannel.WECHAT_PAY, preview.validRows[1].paymentChannel)
    }

    @Test
    fun `expandMissingDefaultCategories is idempotent and adds granular subcategories`() = runTest {
        repo.ensureInitialized()
        val before = repo.categoriesFlow.first().size
        // Fresh seed already contains granular categories -> 0 added
        assertEquals(0, repo.expandMissingDefaultCategories())
        assertEquals(before, repo.categoriesFlow.first().size)

        val cats = repo.categoriesFlow.first()
        val breakfast = cats.firstOrNull { it.name == "早餐" }
        val lunch = cats.firstOrNull { it.name == "午餐" }
        val dinner = cats.firstOrNull { it.name == "晚餐" }
        val pet = cats.firstOrNull { it.name == "宠物" }
        assertNotNull(breakfast)
        assertNotNull(lunch)
        assertNotNull(dinner)
        assertNotNull(pet)

        // Delete one subcategory and verify expand restores it without duplicating others
        val now = DateTimeUtil.nowUtcIso()
        repo.upsertCategory(breakfast!!.copy(deletedAt = now))
        assertEquals(1, repo.expandMissingDefaultCategories())
        assertEquals(before, repo.categoriesFlow.first().size)
    }

    @Test
    fun `zip full backup packs and restores attachment images with path remapping`() = runTest {
        repo.ensureInitialized()
        val now = DateTimeUtil.nowUtcIso()
        val accId = repo.accountsWithBalanceFlow.first().first().account.id
        val catId = repo.categoriesFlow.first().first { it.type == TxType.EXPENSE }.id

        val srcDir = File(context.cacheDir, "zip_src_att").apply { mkdirs() }
        val imgFile = File(srcDir, "att_sample_receipt.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4))
        }
        val att = AttachmentEntity(
            id = UuidV7.generate(),
            transactionId = "",
            localPath = imgFile.absolutePath,
            mime = "image/jpeg",
            size = imgFile.length(),
            createdAt = now,
            updatedAt = now,
        )

        val txId = repo.saveTransaction(
            type = TxType.EXPENSE,
            amountCents = 2800L,
            accountId = accId,
            toAccountId = null,
            categoryId = catId,
            occurredAtUtc = now,
            merchant = "面馆",
            note = "带图记录",
            attachments = listOf(att),
        )

        val zipOut = java.io.ByteArrayOutputStream()
        val packedCount = backupService.exportZipToStream(zipOut)
        assertEquals(1, packedCount)
        val zipBytes = zipOut.toByteArray()

        val preview = backupService.parseZipPreview(java.io.ByteArrayInputStream(zipBytes)).getOrThrow()
        assertEquals(1, preview.attachmentFileCount)
        assertEquals(1, preview.transactionCount)

        // Wipe DB and restore into a brand new attachments directory
        repo.clearAllUserData()
        val dstDir = File(context.cacheDir, "zip_dst_att").apply {
            deleteRecursively()
            mkdirs()
        }
        val restoredCount = backupService.applyZipImport(
            java.io.ByteArrayInputStream(zipBytes),
            ImportConflictMode.OVERWRITE,
            dstDir,
        )
        assertEquals(1, restoredCount)

        val restoredAtts = repo.getAttachmentsForTransaction(txId)
        assertEquals(1, restoredAtts.size)
        val restoredFile = File(restoredAtts.first().localPath)
        assertTrue(restoredFile.exists())
        assertEquals(dstDir.canonicalPath, restoredFile.parentFile?.canonicalPath)
        assertEquals(imgFile.length(), restoredFile.length())

        srcDir.deleteRecursively()
        dstDir.deleteRecursively()
    }

    @Test
    fun `secret box handles empty legacy plaintext and graceful fallback`() {
        assertEquals("", SecretBox.encrypt(""))
        assertEquals("", SecretBox.decrypt(""))
        assertEquals("legacy_plain", SecretBox.decrypt("legacy_plain"))
        val encryptedOrFallback = SecretBox.encrypt("my-webdav-pass")
        assertEquals("my-webdav-pass", SecretBox.decrypt(encryptedOrFallback))
    }
}
