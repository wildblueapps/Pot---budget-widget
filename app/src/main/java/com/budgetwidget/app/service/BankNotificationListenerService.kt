package com.budgetwidget.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.budgetwidget.app.BudgetApplication
import com.budgetwidget.app.R
import com.budgetwidget.app.data.PacingCalculator
import com.budgetwidget.app.data.TransactionSource
import com.budgetwidget.app.logging.ErrorLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BankNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val body = bigText.ifBlank { text }

        if (title.isBlank() && body.isBlank()) return

        serviceScope.launch {
            runCatching {
                val app = application as BudgetApplication
                val settings = app.settingsDataStore.getSettings()
                if (!settings.notifListenerEnabled) return@launch
                if (pkg !in settings.monitoredPackages) return@launch

                val parsed = BankNotificationParser.parse(title, body) ?: return@launch

                val isDup = DuplicateGuard.isDuplicateAndRecord(
                    amountCents = parsed.amountCents,
                    rawText = parsed.rawText,
                    packageName = pkg,
                    windowMinutes = settings.notifDuplicateWindowMinutes
                )
                if (isDup) return@launch

                val signedAmount = if (parsed.isRefund) parsed.amountCents else -parsed.amountCents

                if (settings.notifAutoDeduct) {
                    app.repository.addTransaction(
                        amountCents = signedAmount,
                        note = parsed.merchant,
                        source = if (parsed.isRefund) TransactionSource.REFUND else TransactionSource.NOTIFICATION
                    )
                } else {
                    postConfirmNotification(
                        signedAmountCents = signedAmount,
                        merchant = parsed.merchant,
                        currencySymbol = settings.currencySymbol
                    )
                }
            }.onFailure { err ->
                ErrorLogger.log("NotifListener", "Error processing notification from $pkg", err)
            }
        }
    }

    private fun postConfirmNotification(
        signedAmountCents: Long,
        merchant: String,
        currencySymbol: String
    ) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Spend Confirmation Prompts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Confirm detected bank or Google Wallet transactions before deducting"
        }
        manager.createNotificationChannel(channel)

        val notifId = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        val absFormatted = PacingCalculator.formatMoney(kotlin.math.abs(signedAmountCents), currencySymbol)
        val verb = if (signedAmountCents > 0) "Add refund" else "Deduct"
        val promptTitle = "$verb $absFormatted ($merchant)?"

        val deductIntent = Intent(this, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_DEDUCT
            putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
            putExtra(NotificationActionReceiver.EXTRA_SIGNED_AMOUNT_CENTS, signedAmountCents)
            putExtra(NotificationActionReceiver.EXTRA_MERCHANT, merchant)
        }
        val deductPending = PendingIntent.getBroadcast(
            this,
            notifId,
            deductIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ignoreIntent = Intent(this, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_IGNORE
            putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val ignorePending = PendingIntent.getBroadcast(
            this,
            notifId + 1,
            ignoreIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val actionLabel = if (signedAmountCents > 0) "Add" else "Deduct"
        val built = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_budget)
            .setContentTitle(promptTitle)
            .setContentText("Tap $actionLabel to update your monthly pot immediately.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(0, actionLabel, deductPending)
            .addAction(0, "Ignore", ignorePending)
            .build()

        manager.notify(notifId, built)
    }

    companion object {
        const val CHANNEL_ID = "budget_confirm_prompts"
    }
}
