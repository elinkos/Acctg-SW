package com.example.autocapture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.example.LedgerApplication
import com.example.core.MoneyUtil
import com.example.core.NotificationHelper
import com.example.data.db.TxSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsTransactionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val app = context.applicationContext as? LedgerApplication ?: return
        val container = app.container
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = container.preferences.getSnapshot()
                if (!prefs.smsCaptureEnabled) return@launch

                val fullBody = messages.joinToString("") { it.displayMessageBody.orEmpty() }.trim()
                if (fullBody.isBlank()) return@launch
                val sender = messages.firstOrNull()?.originatingAddress

                val ruleSet = DefaultParsingRules.fromJson(prefs.parsingRulesJson)
                val outcome = BillParserEngine.parse(fullBody, sender, ruleSet)
                if (outcome is ParseOutcome.Irrelevant) return@launch

                val deviceId = container.repository.getOrCreateDeviceId()
                val candidate = BillParserEngine.buildCandidateEntity(
                    rawText = fullBody,
                    source = TxSource.SMS,
                    packageName = sender,
                    deviceId = deviceId,
                    outcome = outcome,
                ) ?: return@launch

                val parsedAmount = candidate.parsedAmount
                if (parsedAmount != null) {
                    val duplicate = container.repository.findDuplicateCandidate(
                        source = TxSource.SMS,
                        amountCents = parsedAmount,
                        parsedTimeUtc = candidate.parsedTime,
                    )
                    if (duplicate != null) return@launch
                }

                container.repository.insertCandidate(candidate)
                if (outcome is ParseOutcome.Parsed) {
                    NotificationHelper.showCandidateCaptured(
                        context = context.applicationContext,
                        title = "短信账单待确认 ${MoneyUtil.formatCents(outcome.amountCents, prefs.currencySymbol)}",
                        body = outcome.merchant ?: fullBody.take(40),
                        notificationId = (candidate.id.hashCode() and 0x7FFFFFFF),
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
