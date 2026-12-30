package com.example.autocapture

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.LedgerApplication
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.NotificationHelper
import java.util.concurrent.TimeUnit

class RecurringBillWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? LedgerApplication ?: return Result.success()
        val container = app.container
        val prefs = container.preferences.getSnapshot()
        val bills = container.repository.getEnabledRecurringBills()
        val nowMillis = System.currentTimeMillis()

        for (bill in bills) {
            val dueMillis = DateTimeUtil.parseUtcIsoToMillis(bill.nextDueAt)
            val remindThresholdMillis = dueMillis - bill.remindDays * 24L * 3600L * 1000L
            if (nowMillis >= remindThresholdMillis) {
                val dueDateStr = DateTimeUtil.formatLocalDate(bill.nextDueAt)
                NotificationHelper.showRecurringReminder(
                    context = applicationContext,
                    title = "周期账单待入账：${bill.name}",
                    body = "金额 ${MoneyUtil.formatCents(bill.amount, prefs.currencySymbol)} · 到期日 $dueDateStr，点击确认入账",
                    notificationId = 20_000 + (bill.id.hashCode() and 0x0FFF),
                )
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "qinghe_recurring_bill_check"

        fun schedule(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                if (!WorkManager.isInitialized()) {
                    WorkManager.initialize(
                        appContext,
                        androidx.work.Configuration.Builder().build(),
                    )
                }
                val request = PeriodicWorkRequestBuilder<RecurringBillWorker>(12, TimeUnit.HOURS)
                    .build()
                WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }
        }
    }
}
