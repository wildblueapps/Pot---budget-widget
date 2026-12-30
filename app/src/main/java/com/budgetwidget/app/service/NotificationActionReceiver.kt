package com.budgetwidget.app.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.budgetwidget.app.BudgetApplication
import com.budgetwidget.app.data.TransactionSource
import com.budgetwidget.app.logging.ErrorLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (notifId != -1) {
            manager.cancel(notifId)
        }

        if (intent.action != ACTION_DEDUCT) return

        val signedAmount = intent.getLongExtra(EXTRA_SIGNED_AMOUNT_CENTS, 0L)
        val merchant = intent.getStringExtra(EXTRA_MERCHANT).orEmpty().ifBlank { "Card payment" }
        if (signedAmount == 0L) return

        val app = context.applicationContext as? BudgetApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.repository.addTransaction(
                    amountCents = signedAmount,
                    note = merchant,
                    source = if (signedAmount > 0) TransactionSource.REFUND else TransactionSource.NOTIFICATION
                )
            } catch (t: Throwable) {
                ErrorLogger.log("NotifAction", "Failed to save confirmed transaction", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_DEDUCT = "com.budgetwidget.app.ACTION_NOTIF_DEDUCT"
        const val ACTION_IGNORE = "com.budgetwidget.app.ACTION_NOTIF_IGNORE"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
        const val EXTRA_SIGNED_AMOUNT_CENTS = "extra_signed_amount_cents"
        const val EXTRA_MERCHANT = "extra_merchant"
    }
}
