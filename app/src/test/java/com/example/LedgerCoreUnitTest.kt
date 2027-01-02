package com.example

import com.example.autocapture.BillParserEngine
import com.example.autocapture.ParseOutcome
import com.example.core.AccountingEngine
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.SecurityUtil
import com.example.core.UuidV7
import com.example.data.db.AccountEntity
import com.example.data.db.AccountType
import com.example.data.db.PaymentChannel
import com.example.data.db.TransactionEntity
import com.example.data.db.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.Calendar

class LedgerCoreUnitTest {
    @Test
    fun `money expression evaluates to exact integer cents`() {
        assertEquals(1250L, MoneyUtil.evaluateExpressionToCents("12.5"))
        assertEquals(2080L, MoneyUtil.evaluateExpressionToCents("12.50+8.3"))
        assertEquals(1780L, MoneyUtil.evaluateExpressionToCents("12.50+8.3-3"))
        assertEquals("¥1,234.56", MoneyUtil.formatCents(123456L))
        assertEquals("-¥50.00", MoneyUtil.formatCents(-5000L))
    }

    @Test
    fun `uuidv7 generates unique chronological identifiers`() {
        val id1 = UuidV7.generate(1700000000000L)
        val id2 = UuidV7.generate(1700000005000L)
        assertNotEquals(id1, id2)
        assertTrue(id2 > id1)
        assertEquals(36, id1.length)
    }

    @Test
    fun `bill parser extracts wechat alipay bank amounts and ignores otp`() {
        val wx = BillParserEngine.parse(
            rawText = "微信支付：向星巴克付款38.50元",
            packageName = "com.tencent.mm",
        )
        assertTrue(wx is ParseOutcome.Parsed)
        wx as ParseOutcome.Parsed
        assertEquals(3850L, wx.amountCents)
        assertEquals("expense", wx.txType)
        assertEquals("微信钱包", wx.accountHint)

        val aliIncome = BillParserEngine.parse(
            rawText = "支付宝：收到一笔转账 200.00元，来自张三",
            packageName = "com.eg.android.AlipayGphone",
        )
        assertTrue(aliIncome is ParseOutcome.Parsed)
        aliIncome as ParseOutcome.Parsed
        assertEquals(20000L, aliIncome.amountCents)
        assertEquals("income", aliIncome.txType)

        val otp = BillParserEngine.parse(
            rawText = "【招商银行】验证码 482910，您正在进行消费认证",
            packageName = "cmb.pb",
        )
        assertTrue(otp is ParseOutcome.Irrelevant)
    }

    @Test
    fun `pin hashing and verification works securely`() {
        val salt = SecurityUtil.generateSalt()
        val hash = SecurityUtil.hashPin("135790", salt)
        assertTrue(hash.startsWith("sha256-iter$"))
        assertTrue(SecurityUtil.verifyPin("135790", salt, hash))
        assertFalse(SecurityUtil.verifyPin("000000", salt, hash))

        // Backward compatibility with legacy single-round SHA-256 hashes
        val legacyHash = MessageDigest.getInstance("SHA-256")
            .digest("$salt:246810".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        assertTrue(SecurityUtil.verifyPin("246810", salt, legacyHash))
        assertFalse(SecurityUtil.verifyPin("111111", salt, legacyHash))
    }

    @Test
    fun `bill parser extracts comma formatted bank amount`() {
        val bank = BillParserEngine.parse(
            rawText = "您尾号1234储蓄卡支出人民币1,234.50元，商户：山姆会员店",
            packageName = "cmb.pb",
        )
        assertTrue(bank is ParseOutcome.Parsed)
        bank as ParseOutcome.Parsed
        assertEquals(123450L, bank.amountCents)
        assertEquals("expense", bank.txType)
    }

    @Test
    fun `formatDayHeader labels today and yesterday correctly`() {
        val todayKey = DateTimeUtil.localDayKey(DateTimeUtil.nowUtcIso())
        assertTrue(DateTimeUtil.formatDayHeader(todayKey).startsWith("今天"))

        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayKey = DateTimeUtil.localDayKey(DateTimeUtil.formatUtcIso(cal.timeInMillis))
        assertTrue(DateTimeUtil.formatDayHeader(yesterdayKey).startsWith("昨天"))
    }

    @Test
    fun `custom billing cycle period and range handle payday boundaries correctly`() {
        val beforePayday = Calendar.getInstance().apply {
            set(2026, Calendar.MARCH, 9, 14, 0, 0)
        }.timeInMillis
        val onPayday = Calendar.getInstance().apply {
            set(2026, Calendar.MARCH, 10, 9, 0, 0)
        }.timeInMillis

        assertEquals("2026-02", DateTimeUtil.cyclePeriodOf(beforePayday, startDay = 10))
        assertEquals("2026-03", DateTimeUtil.cyclePeriodOf(onPayday, startDay = 10))
        assertEquals("3月10日-4月9日", DateTimeUtil.formatCycleLabel("2026-03", startDay = 10))
        assertEquals("2026年3月", DateTimeUtil.formatCycleLabel("2026-03", startDay = 1))

        val (startUtc, endUtc) = DateTimeUtil.cycleRangeUtcIso("2026-03", startDay = 10)
        val beforeIso = DateTimeUtil.formatUtcIso(beforePayday)
        val onIso = DateTimeUtil.formatUtcIso(onPayday)
        assertFalse(beforeIso in startUtc..endUtc)
        assertTrue(onIso in startUtc..endUtc)

        val days = DateTimeUtil.daysUntilDayOfMonth(15)
        assertTrue(days in 0..31)
    }

    @Test
    fun `accounting engine preserves all double entry identities including cross period refunds and bound card channel`() {
        val now = "2026-03-01T00:00:00.000Z"
        val debit = AccountEntity("debit", "招行储蓄卡", AccountType.DEBIT_CARD, 100_000L, includeInAssets = true, createdAt = now, updatedAt = now)
        val credit = AccountEntity("credit", "招行信用卡", AccountType.CREDIT_CARD, -20_000L, includeInAssets = true, createdAt = now, updatedAt = now)
        val wallet = AccountEntity("wallet", "微信钱包", AccountType.EWALLET, 0L, includeInAssets = true, createdAt = now, updatedAt = now)
        val ext = AccountEntity("ext", "借出代管账户", AccountType.OTHER, 0L, includeInAssets = false, createdAt = now, updatedAt = now)

        val txs = listOf(
            // Prior month expense of 500.00 via WeChat bound to debit card
            TransactionEntity("t0", TxType.EXPENSE, 50_000L, "debit", null, "cat-shop", "2026-02-15T10:00:00.000Z", "京东", null, paymentChannel = PaymentChannel.WECHAT_PAY, createdAt = now, updatedAt = now),
            // Current month income 1000.00
            TransactionEntity("t1", TxType.INCOME, 100_000L, "debit", null, "cat-sal", "2026-03-05T10:00:00.000Z", "公司", null, createdAt = now, updatedAt = now),
            // Current month expense 200.00 via WeChat bound to debit card (wallet stays 0!)
            TransactionEntity("t2", TxType.EXPENSE, 20_000L, "debit", null, "cat-food", "2026-03-08T10:00:00.000Z", "星巴克", null, paymentChannel = PaymentChannel.WECHAT_PAY, createdAt = now, updatedAt = now),
            // Cross-period refund of 500.00 back to debit -> makes net expense NEGATIVE (-300.00)!
            TransactionEntity("t3", TxType.REFUND, 50_000L, "debit", null, "cat-shop", "2026-03-10T10:00:00.000Z", "京东", null, paymentChannel = PaymentChannel.WECHAT_PAY, refundedTxId = "t0", createdAt = now, updatedAt = now),
            // Internal credit card repayment 200.00 from debit -> credit (no P&L impact)
            TransactionEntity("t4", TxType.TRANSFER, 20_000L, "debit", "credit", null, "2026-03-12T10:00:00.000Z", null, "还款", createdAt = now, updatedAt = now),
            // External transfer 100.00 out to excluded account
            TransactionEntity("t5", TxType.TRANSFER, 10_000L, "debit", "ext", null, "2026-03-15T10:00:00.000Z", null, "转出", createdAt = now, updatedAt = now),
        )

        val report = AccountingEngine.buildPeriodReport(
            accounts = listOf(debit, credit, wallet, ext),
            allTransactions = txs,
            periodStartUtc = "2026-03-01T00:00:00.000Z",
            periodEndUtc = "2026-03-31T23:59:59.999Z",
            prevStartUtc = "2026-02-01T00:00:00.000Z",
            prevEndUtc = "2026-02-28T23:59:59.999Z",
        )

        // Unclamped net expense: 200 - 500 = -300.00
        assertEquals(100_000L, report.incomeStatement.grossIncome)
        assertEquals(-30_000L, report.incomeStatement.netExpense)
        assertEquals(130_000L, report.incomeStatement.netIncome)
        assertEquals(50_000L, report.incomeStatement.prevNetExpense)

        // All accounting identities MUST balance to zero
        assertEquals(0L, report.balanceSheet.equityIdentityDiff)
        assertEquals(0L, report.cashFlow.reconciliationDiff)
        assertTrue(report.trialBalance.isBalanced)
        assertEquals(report.trialBalance.totalDebits, report.trialBalance.totalCredits)

        // WeChat wallet balance MUST remain 0 (bound-card payment debited the card, not wallet!)
        val walletRow = report.trialBalance.accountRows.first { it.account.id == "wallet" }
        assertEquals(0L, walletRow.closingBalance)
        assertEquals(20_000L, report.cashFlow.internalTransferVolume)
        assertEquals(-10_000L, report.cashFlow.externalTransferNet)
    }
}
