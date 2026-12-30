package com.example.autocapture

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.LedgerApplication
import com.example.core.DateTimeUtil
import com.example.core.MoneyUtil
import com.example.core.NotificationHelper
import com.example.data.db.TxSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class LedgerNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return // Never capture our own alerts

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val combined = listOf(title, bigText.ifBlank { text })
            .filter { it.isNotBlank() }
            .joinToString("：")
            .trim()
        if (combined.isBlank()) return

        val app = applicationContext as? LedgerApplication ?: return
        val container = app.container

        serviceScope.launch {
            val prefs = container.preferences.getSnapshot()
            if (!prefs.notificationCaptureEnabled) return@launch

            val ruleSet = DefaultParsingRules.fromJson(prefs.parsingRulesJson)
            val outcome = BillParserEngine.parse(combined, pkg, ruleSet)
            if (outcome is ParseOutcome.Irrelevant) return@launch

            val deviceId = container.repository.getOrCreateDeviceId()
            val candidate = BillParserEngine.buildCandidateEntity(
                rawText = combined,
                source = TxSource.NOTIFICATION,
                packageName = pkg,
                deviceId = deviceId,
                outcome = outcome,
                timestampMillis = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis(),
            ) ?: return@launch

            // 5-minute deduplication by source + parsedAmount
            val parsedAmount = candidate.parsedAmount
            if (parsedAmount != null) {
                val duplicate = container.repository.findDuplicateCandidate(
                    source = TxSource.NOTIFICATION,
                    amountCents = parsedAmount,
                    parsedTimeUtc = candidate.parsedTime,
                )
                if (duplicate != null) return@launch
            }

            container.repository.insertCandidate(candidate)
            if (outcome is ParseOutcome.Parsed) {
                NotificationHelper.showCandidateCaptured(
                    context = applicationContext,
                    title = "捕获到待确认账单 ${MoneyUtil.formatCents(outcome.amountCents, prefs.currencySymbol)}",
                    body = outcome.merchant ?: combined.take(40),
                    notificationId = (candidate.id.hashCode() and 0x7FFFFFFF),
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ) ?: return false
            val componentName = ComponentName(context, LedgerNotificationListenerService::class.java)
            return flat.split(":").any {
                ComponentName.unflattenFromString(it) == componentName
            }
        }
    }
}
