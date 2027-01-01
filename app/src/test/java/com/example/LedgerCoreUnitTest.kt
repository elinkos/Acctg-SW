package com.example

import com.example.autocapture.BillParserEngine
import com.example.autocapture.ParseOutcome
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.SecurityUtil
import com.example.core.UuidV7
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
}
