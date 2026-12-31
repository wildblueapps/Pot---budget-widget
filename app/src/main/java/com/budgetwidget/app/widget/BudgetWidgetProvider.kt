package com.budgetwidget.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.budgetwidget.app.BudgetApplication
import com.budgetwidget.app.data.TransactionSource
import com.budgetwidget.app.logging.ErrorLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BudgetWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        runAsync(context) {
            BudgetWidgetUpdater.updateAllWidgets(context)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        runAsync(context) {
            BudgetWidgetUpdater.updateAllWidgets(context)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val app = context.applicationContext as? BudgetApplication ?: return

        when (intent.action) {
            BudgetWidgetUpdater.ACTION_QUICK_ADD -> {
                val amountCents = intent.getLongExtra(BudgetWidgetUpdater.EXTRA_AMOUNT_CENTS, 0L)
                if (amountCents != 0L) {
                    runAsync(context) {
                        app.repository.addTransaction(
                            amountCents = amountCents,
                            note = "Quick spend",
                            source = TransactionSource.QUICK_ADD
                        )
                    }
                }
            }

            BudgetWidgetUpdater.ACTION_UNDO_LAST -> {
                runAsync(context) {
                    app.repository.undoLastTransaction()
                }
            }

            BudgetWidgetUpdater.ACTION_REFRESH,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED -> {
                runAsync(context) {
                    app.repository.checkAndRolloverCycleIfNeeded()
                    BudgetWidgetUpdater.updateAllWidgets(context)
                }
            }
        }
    }

    private fun runAsync(context: Context, block: suspend () -> Unit) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                block()
            } catch (t: Throwable) {
                ErrorLogger.log("WidgetProvider", "Async widget operation failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
