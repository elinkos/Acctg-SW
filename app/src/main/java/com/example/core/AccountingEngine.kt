package com.example.core

import com.example.data.db.AccountEntity
import com.example.data.db.AccountType
import com.example.data.db.TransactionEntity
import com.example.data.db.TxType
import kotlin.math.abs

/**
 * Pure, double-entry-consistent personal accounting engine.
 *
 * Posting rules (Debit = Credit for every transaction):
 * - expense : Dr Expense(category) / Cr Account(funding account)
 * - income  : Dr Account(funding account) / Cr Income(category)
 * - refund  : Dr Account(receiving account) / Cr Expense(category offset; covers refunds & reimbursements)
 * - transfer: Dr ToAccount / Cr FromAccount (internal transfer cancels out across in-scope accounts)
 *
 * Fundamental identities preserved without clamping:
 * - Balance Sheet: Assets - Liabilities = Net Worth (Equity)
 * - Equity Roll-Forward: Opening Net Worth + Period Net Income = Closing Net Worth
 * - Cash Flow: Opening Cash + Operating Net + External Transfer Net = Closing Cash
 * - Trial Balance: Total Debits == Total Credits
 */
object AccountingEngine {

    data class IncomeStatement(
        val grossIncome: Long,
        val grossExpense: Long,
        val refundOffset: Long,
        val netExpense: Long, // unclamped: may be negative on cross-period refund
        val netIncome: Long, // grossIncome - netExpense
        val savingsRatePercent: Int?, // null when grossIncome <= 0
        val prevGrossIncome: Long,
        val prevNetExpense: Long,
        val prevNetIncome: Long,
    )

    data class BalanceSheetLine(
        val account: AccountEntity,
        val closingBalance: Long, // signed raw balance (credit card debt is negative)
        val displayAmount: Long, // positive magnitude for display in its section
        val isCreditOverpayment: Boolean = false,
    )

    data class BalanceSheet(
        val liquidAssets: List<BalanceSheetLine>, // cash, ewallet
        val bankDeposits: List<BalanceSheetLine>, // debit_card
        val otherAssets: List<BalanceSheetLine>, // other
        val liabilities: List<BalanceSheetLine>, // credit_card + negative asset overdrafts
        val totalAssets: Long,
        val totalLiabilities: Long,
        val netWorth: Long, // totalAssets - totalLiabilities
        val openingNetWorth: Long,
        val equityIdentityDiff: Long, // netWorth - (openingNetWorth + periodNetIncome) -> must be 0
    )

    data class CashFlowStatement(
        val openingCash: Long,
        val operatingInflow: Long, // income + refund
        val operatingOutflow: Long, // expense
        val operatingNet: Long, // operatingInflow - operatingOutflow
        val internalTransferVolume: Long, // informational only (nets to 0 across in-scope accounts)
        val externalTransferNet: Long, // transfers between in-scope & excluded accounts
        val netCashChange: Long, // operatingNet + externalTransferNet
        val closingCash: Long,
        val reconciliationDiff: Long, // closingCash - (openingCash + netCashChange) -> must be 0
    )

    data class AccountLedgerRow(
        val account: AccountEntity,
        val openingBalance: Long,
        val debitTotal: Long, // increases asset / reduces liability
        val creditTotal: Long, // decreases asset / increases liability
        val closingBalance: Long, // openingBalance + debitTotal - creditTotal
    )

    data class TrialBalance(
        val totalDebits: Long,
        val totalCredits: Long,
        val isBalanced: Boolean,
        val accountRows: List<AccountLedgerRow>,
    )

    data class ChannelBreakdownItem(
        val channelKey: String?, // null = unspecified
        val netExpenseCents: Long,
        val transactionCount: Int,
        val share: Float,
    )

    data class PeriodFinancialReport(
        val incomeStatement: IncomeStatement,
        val balanceSheet: BalanceSheet,
        val cashFlow: CashFlowStatement,
        val trialBalance: TrialBalance,
        val channelBreakdown: List<ChannelBreakdownItem>,
    )

    fun buildPeriodReport(
        accounts: List<AccountEntity>,
        allTransactions: List<TransactionEntity>,
        periodStartUtc: String,
        periodEndUtc: String,
        prevStartUtc: String,
        prevEndUtc: String,
    ): PeriodFinancialReport {
        val inScopeAccounts = accounts.filter { it.includeInAssets }
        val inScopeIds = inScopeAccounts.mapTo(HashSet()) { it.id }

        val openingByAcc = mutableMapOf<String, Long>()
        val closingByAcc = mutableMapOf<String, Long>()
        val debitByAcc = mutableMapOf<String, Long>()
        val creditByAcc = mutableMapOf<String, Long>()

        for (acc in accounts) {
            openingByAcc[acc.id] = acc.initialBalance
            closingByAcc[acc.id] = acc.initialBalance
            debitByAcc[acc.id] = 0L
            creditByAcc[acc.id] = 0L
        }

        // Period P&L accumulators (only in-scope accounts affect personal Equity & Cash Flow!)
        var grossIncome = 0L
        var grossExpense = 0L
        var refundOffset = 0L
        var prevIncome = 0L
        var prevGrossExpense = 0L
        var prevRefund = 0L

        var internalTransferVolume = 0L
        var externalTransferNet = 0L

        // Double-entry trial balance accumulators (over all active transactions in the period)
        var totalDebits = 0L
        var totalCredits = 0L

        val channelNetExpense = mutableMapOf<String?, Long>()
        val channelCounts = mutableMapOf<String?, Int>()

        for (tx in allTransactions) {
            val occ = tx.occurredAt
            val isBeforePeriod = occ < periodStartUtc
            val isInPeriod = occ in periodStartUtc..periodEndUtc
            val isUpToEnd = occ <= periodEndUtc
            val isInPrev = occ in prevStartUtc..prevEndUtc

            // Account balance accumulation (opening before periodStart, closing through periodEnd)
            fun applySignedDelta(accId: String?, delta: Long) {
                if (accId == null) return
                if (isBeforePeriod) {
                    openingByAcc[accId] = (openingByAcc[accId] ?: 0L) + delta
                }
                if (isUpToEnd) {
                    closingByAcc[accId] = (closingByAcc[accId] ?: 0L) + delta
                }
            }

            when (tx.type) {
                TxType.EXPENSE -> {
                    applySignedDelta(tx.accountId, -tx.amount)
                    if (isInPeriod) {
                        // Dr Expense / Cr Account
                        creditByAcc[tx.accountId] = (creditByAcc[tx.accountId] ?: 0L) + tx.amount
                        totalDebits += tx.amount
                        totalCredits += tx.amount
                        if (tx.accountId in inScopeIds) {
                            grossExpense += tx.amount
                            val ch = tx.paymentChannel?.takeIf { it.isNotBlank() }
                            channelNetExpense[ch] = (channelNetExpense[ch] ?: 0L) + tx.amount
                            channelCounts[ch] = (channelCounts[ch] ?: 0) + 1
                        }
                    }
                    if (isInPrev && tx.accountId in inScopeIds) {
                        prevGrossExpense += tx.amount
                    }
                }
                TxType.INCOME -> {
                    applySignedDelta(tx.accountId, +tx.amount)
                    if (isInPeriod) {
                        // Dr Account / Cr Income
                        debitByAcc[tx.accountId] = (debitByAcc[tx.accountId] ?: 0L) + tx.amount
                        totalDebits += tx.amount
                        totalCredits += tx.amount
                        if (tx.accountId in inScopeIds) {
                            grossIncome += tx.amount
                        }
                    }
                    if (isInPrev && tx.accountId in inScopeIds) {
                        prevIncome += tx.amount
                    }
                }
                TxType.REFUND -> {
                    applySignedDelta(tx.accountId, +tx.amount)
                    if (isInPeriod) {
                        // Dr Account / Cr Expense (offset)
                        debitByAcc[tx.accountId] = (debitByAcc[tx.accountId] ?: 0L) + tx.amount
                        totalDebits += tx.amount
                        totalCredits += tx.amount
                        if (tx.accountId in inScopeIds) {
                            refundOffset += tx.amount
                            val ch = tx.paymentChannel?.takeIf { it.isNotBlank() }
                            channelNetExpense[ch] = (channelNetExpense[ch] ?: 0L) - tx.amount
                        }
                    }
                    if (isInPrev && tx.accountId in inScopeIds) {
                        prevRefund += tx.amount
                    }
                }
                TxType.TRANSFER -> {
                    applySignedDelta(tx.accountId, -tx.amount)
                    applySignedDelta(tx.toAccountId, +tx.amount)
                    if (isInPeriod) {
                        // Dr ToAccount / Cr FromAccount
                        creditByAcc[tx.accountId] = (creditByAcc[tx.accountId] ?: 0L) + tx.amount
                        tx.toAccountId?.let { toId ->
                            debitByAcc[toId] = (debitByAcc[toId] ?: 0L) + tx.amount
                        }
                        totalDebits += tx.amount
                        totalCredits += tx.amount

                        val fromIn = tx.accountId in inScopeIds
                        val toIn = tx.toAccountId != null && tx.toAccountId in inScopeIds
                        when {
                            fromIn && toIn -> internalTransferVolume += tx.amount
                            fromIn && !toIn -> externalTransferNet -= tx.amount
                            !fromIn && toIn -> externalTransferNet += tx.amount
                        }
                    }
                }
            }
        }

        val netExpense = grossExpense - refundOffset
        val netIncome = grossIncome - netExpense
        val prevNetExpense = prevGrossExpense - prevRefund
        val prevNetIncome = prevIncome - prevNetExpense
        val savingsRate = if (grossIncome > 0L) {
            ((netIncome * 100L) / grossIncome).toInt()
        } else {
            null
        }

        val incomeStatement = IncomeStatement(
            grossIncome = grossIncome,
            grossExpense = grossExpense,
            refundOffset = refundOffset,
            netExpense = netExpense,
            netIncome = netIncome,
            savingsRatePercent = savingsRate,
            prevGrossIncome = prevIncome,
            prevNetExpense = prevNetExpense,
            prevNetIncome = prevNetIncome,
        )

        // Balance Sheet as of periodEndUtc (in-scope accounts, including archived accounts with historical balance!)
        val liquidAssets = mutableListOf<BalanceSheetLine>()
        val bankDeposits = mutableListOf<BalanceSheetLine>()
        val otherAssets = mutableListOf<BalanceSheetLine>()
        val liabilities = mutableListOf<BalanceSheetLine>()

        var totalAssets = 0L
        var totalLiabilities = 0L
        var openingNetWorth = 0L
        var closingRawNetWorth = 0L

        for (acc in inScopeAccounts) {
            val openBal = openingByAcc[acc.id] ?: 0L
            val closeBal = closingByAcc[acc.id] ?: 0L
            openingNetWorth += openBal
            closingRawNetWorth += closeBal

            if (acc.archived && closeBal == 0L) continue

            if (acc.type == AccountType.CREDIT_CARD) {
                if (closeBal <= 0L) {
                    val debt = abs(closeBal)
                    liabilities += BalanceSheetLine(acc, closeBal, debt, isCreditOverpayment = false)
                    totalLiabilities += debt
                } else {
                    // Credit card overpayment (溢缴款) is an asset-side balance / credit
                    liabilities += BalanceSheetLine(acc, closeBal, closeBal, isCreditOverpayment = true)
                    totalLiabilities -= closeBal
                }
            } else if (closeBal < 0L) {
                // Overdrawn asset account shown on liability side
                val debt = abs(closeBal)
                liabilities += BalanceSheetLine(acc, closeBal, debt, isCreditOverpayment = false)
                totalLiabilities += debt
            } else {
                val line = BalanceSheetLine(acc, closeBal, closeBal)
                when (acc.type) {
                    AccountType.CASH, AccountType.EWALLET -> liquidAssets += line
                    AccountType.DEBIT_CARD -> bankDeposits += line
                    else -> otherAssets += line
                }
                totalAssets += closeBal
            }
        }

        val netWorth = totalAssets - totalLiabilities
        val balanceSheet = BalanceSheet(
            liquidAssets = liquidAssets,
            bankDeposits = bankDeposits,
            otherAssets = otherAssets,
            liabilities = liabilities,
            totalAssets = totalAssets,
            totalLiabilities = totalLiabilities,
            netWorth = netWorth,
            openingNetWorth = openingNetWorth,
            equityIdentityDiff = closingRawNetWorth - (openingNetWorth + netIncome + externalTransferNet),
        )

        val operatingInflow = grossIncome + refundOffset
        val operatingOutflow = grossExpense
        val operatingNet = operatingInflow - operatingOutflow
        val netCashChange = operatingNet + externalTransferNet
        val cashFlow = CashFlowStatement(
            openingCash = openingNetWorth,
            operatingInflow = operatingInflow,
            operatingOutflow = operatingOutflow,
            operatingNet = operatingNet,
            internalTransferVolume = internalTransferVolume,
            externalTransferNet = externalTransferNet,
            netCashChange = netCashChange,
            closingCash = closingRawNetWorth,
            reconciliationDiff = closingRawNetWorth - (openingNetWorth + netCashChange),
        )

        val accountRows = accounts
            .filter { !it.archived || (openingByAcc[it.id] ?: 0L) != 0L || (debitByAcc[it.id] ?: 0L) != 0L || (creditByAcc[it.id] ?: 0L) != 0L }
            .map { acc ->
                val open = openingByAcc[acc.id] ?: 0L
                val dr = debitByAcc[acc.id] ?: 0L
                val cr = creditByAcc[acc.id] ?: 0L
                AccountLedgerRow(
                    account = acc,
                    openingBalance = open,
                    debitTotal = dr,
                    creditTotal = cr,
                    closingBalance = open + dr - cr,
                )
            }

        val trialBalance = TrialBalance(
            totalDebits = totalDebits,
            totalCredits = totalCredits,
            isBalanced = totalDebits == totalCredits,
            accountRows = accountRows,
        )

        val positiveChannelTotal = channelNetExpense.values.filter { it > 0L }.sum()
        val channelBreakdown = channelNetExpense.entries
            .filter { it.value != 0L }
            .map { (ch, amt) ->
                ChannelBreakdownItem(
                    channelKey = ch,
                    netExpenseCents = amt,
                    transactionCount = channelCounts[ch] ?: 0,
                    share = if (positiveChannelTotal > 0L && amt > 0L) {
                        amt.toFloat() / positiveChannelTotal.toFloat()
                    } else 0f,
                )
            }
            .sortedByDescending { it.netExpenseCents }

        return PeriodFinancialReport(
            incomeStatement = incomeStatement,
            balanceSheet = balanceSheet,
            cashFlow = cashFlow,
            trialBalance = trialBalance,
            channelBreakdown = channelBreakdown,
        )
    }
}
