package com.example.quick

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.LedgerApplication
import com.example.MainActivity
import com.example.R
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.NotificationHelper
import com.example.data.db.TxType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class QuickLedgerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                updateWidgets(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_LOG_TOP_TEMPLATE) {
            val pendingResult = goAsync()
            widgetScope.launch {
                try {
                    val app = context.applicationContext as? LedgerApplication ?: return@launch
                    val tpl = app.container.repository.quickTemplatesFlow.first().firstOrNull()
                    if (tpl != null) {
                        app.container.repository.logQuickTemplate(tpl)
                    }
                    refreshAll(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_LOG_TOP_TEMPLATE = "com.example.quick.ACTION_LOG_TOP_TEMPLATE"
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun refreshAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, QuickLedgerWidgetProvider::class.java),
                )
                if (ids.isNotEmpty()) {
                    widgetScope.launch {
                        updateWidgets(context, manager, ids)
                    }
                }
            }
        }

        private suspend fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            appWidgetIds: IntArray,
        ) {
            val app = context.applicationContext as? LedgerApplication ?: return
            val container = app.container
            val prefs = container.preferences.getSnapshot()
            val cycle = DateTimeUtil.currentCyclePeriod(prefs.billingCycleStartDay)
            val (start, end) = DateTimeUtil.cycleRangeUtcIso(cycle, prefs.billingCycleStartDay)
            val monthExpense = container.database.transactionDao().sumExpenseInRange(start, end).coerceAtLeast(0L)
            val pendingCount = container.repository.pendingCandidateCountFlow.first()
            val topTemplate = container.repository.quickTemplatesFlow.first().firstOrNull()

            val expenseIntent = Intent(context, QuickEntryActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(QuickEntryActivity.EXTRA_TX_TYPE, TxType.EXPENSE)
            }
            val expensePi = PendingIntent.getActivity(
                context,
                8001,
                expenseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val incomeIntent = Intent(context, QuickEntryActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(QuickEntryActivity.EXTRA_TX_TYPE, TxType.INCOME)
            }
            val incomePi = PendingIntent.getActivity(
                context,
                8002,
                incomeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val candIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(NotificationHelper.EXTRA_NAV_DESTINATION, NotificationHelper.DEST_CANDIDATES)
            }
            val candPi = PendingIntent.getActivity(
                context,
                8003,
                candIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val tplPi = if (topTemplate != null) {
                val tplIntent = Intent(context, QuickLedgerWidgetProvider::class.java).apply {
                    action = ACTION_LOG_TOP_TEMPLATE
                }
                PendingIntent.getBroadcast(
                    context,
                    8004,
                    tplIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            } else {
                expensePi
            }

            val rootPi = PendingIntent.getActivity(
                context,
                8005,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            appWidgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.widget_quick_ledger)
                views.setTextViewText(
                    R.id.widget_month_expense,
                    MoneyUtil.formatCents(monthExpense, prefs.currencySymbol),
                )
                views.setTextViewText(R.id.widget_candidate_badge, "候选 $pendingCount")
                views.setTextViewText(
                    R.id.widget_btn_template,
                    topTemplate?.let { "${it.name} ${MoneyUtil.centsToPlainYuan(it.amount)}" } ?: "快速记账",
                )
                views.setOnClickPendingIntent(R.id.widget_root, rootPi)
                views.setOnClickPendingIntent(R.id.widget_btn_expense, expensePi)
                views.setOnClickPendingIntent(R.id.widget_btn_income, incomePi)
                views.setOnClickPendingIntent(R.id.widget_candidate_badge, candPi)
                views.setOnClickPendingIntent(R.id.widget_btn_template, tplPi)
                manager.updateAppWidget(widgetId, views)
            }
        }
    }
}
