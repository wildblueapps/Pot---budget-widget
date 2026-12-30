package com.budgetwidget.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.budgetwidget.app.BudgetApplication
import com.budgetwidget.app.R
import com.budgetwidget.app.data.PacingCalculator
import com.budgetwidget.app.data.PacingStatus
import com.budgetwidget.app.logging.ErrorLogger
import com.budgetwidget.app.overlay.FloatingNumpadActivity
import com.budgetwidget.app.overlay.FloatingVoiceActivity
import com.budgetwidget.app.ui.MainActivity
import kotlin.math.abs

object BudgetWidgetUpdater {

    const val ACTION_QUICK_ADD = "com.budgetwidget.app.ACTION_QUICK_ADD"
    const val ACTION_UNDO_LAST = "com.budgetwidget.app.ACTION_UNDO_LAST"
    const val ACTION_REFRESH = "com.budgetwidget.app.ACTION_REFRESH"
    const val EXTRA_AMOUNT_CENTS = "extra_amount_cents"

    suspend fun updateAllWidgets(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val component = ComponentName(appContext, BudgetWidgetProvider::class.java)
        val widgetIds = manager.getAppWidgetIds(component)
        if (widgetIds.isEmpty()) return

        val app = appContext as? BudgetApplication ?: return
        val (settings, snapshot, transactions) = app.repository.getWidgetSnapshot()
        val symbol = settings.currencySymbol

        for (widgetId in widgetIds) {
            runCatching {
                val options = manager.getAppWidgetOptions(widgetId)
                val minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320).coerceAtLeast(240)
                val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 300).coerceAtLeast(220)

                val views = RemoteViews(appContext.packageName, R.layout.widget_budget)

                // Dynamic opacity glass background
                val bgBitmap = PacingBarBitmapRenderer.renderGlassBackground(
                    context = appContext,
                    opacity = settings.widgetOpacity,
                    widthDp = minWidthDp,
                    heightDp = minHeightDp
                )
                views.setImageViewBitmap(R.id.widget_bg_image, bgBitmap)

                // 1. Header -> Settings gear icon
                val settingsIntent = Intent(appContext, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_START_DESTINATION, MainActivity.DEST_SETTINGS)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                views.setOnClickPendingIntent(
                    R.id.widget_btn_settings,
                    PendingIntent.getActivity(
                        appContext,
                        101,
                        settingsIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )

                // 2. Primary Balance -> Opens Transaction Log
                views.setTextViewText(
                    R.id.widget_balance_amount,
                    PacingCalculator.formatMoney(snapshot.remainingCents, symbol)
                )
                val potLabel = PacingCalculator.formatMoney(
                    snapshot.totalAvailablePotCents,
                    symbol,
                    compactWhole = true
                )
                val subtitle = if (snapshot.rolloverCents > 0L) {
                    "left of $potLabel pot (incl. rollover)"
                } else {
                    "left of $potLabel budget"
                }
                views.setTextViewText(R.id.widget_balance_subtitle, subtitle)

                val openLogIntent = Intent(appContext, MainActivity::class.java).apply {
                    putExtra(MainActivity.EXTRA_START_DESTINATION, MainActivity.DEST_LOG)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openLogPendingIntent = PendingIntent.getActivity(
                    appContext,
                    102,
                    openLogIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_balance_container, openLogPendingIntent)

                // 3. Daily Safe-to-Spend Pill
                val dailyText = "${PacingCalculator.formatMoney(snapshot.dailySafeCents, symbol)} / day safe to spend"
                views.setTextViewText(R.id.widget_daily_safe_pill, dailyText)
                val (pillBg, pillTextColor) = when (snapshot.status) {
                    PacingStatus.ON_TRACK -> R.drawable.widget_pill_green to Color.parseColor("#86EFAC")
                    PacingStatus.CAUTION -> R.drawable.widget_pill_amber to Color.parseColor("#FDE68A")
                    PacingStatus.DANGER -> R.drawable.widget_pill_red to Color.parseColor("#FCA5A5")
                }
                views.setInt(R.id.widget_daily_safe_pill, "setBackgroundResource", pillBg)
                views.setTextColor(R.id.widget_daily_safe_pill, pillTextColor)

                // 4. Canvas Pacing Progress Bar + Subtitle
                val barBitmap = PacingBarBitmapRenderer.renderPacingBar(
                    context = appContext,
                    spendFraction = snapshot.spendFraction,
                    paceFraction = snapshot.paceFraction,
                    status = snapshot.status,
                    widthDp = (minWidthDp - 28).coerceAtLeast(200),
                    heightDp = 18
                )
                views.setImageViewBitmap(R.id.widget_pacing_bar_image, barBitmap)
                val dayWord = if (snapshot.daysLeft == 1) "day" else "days"
                views.setTextViewText(
                    R.id.widget_pacing_subtitle,
                    "Day ${snapshot.daysElapsed} of ${snapshot.totalDaysInCycle} • ${snapshot.daysLeft} $dayWord until payday (${snapshot.nextPaydayFormatted}) • ${snapshot.status.label}"
                )

                // 5. Quick-Add Row (4 customizable deduction chips + Refund chip)
                val chipIds = listOf(
                    R.id.widget_chip_1,
                    R.id.widget_chip_2,
                    R.id.widget_chip_3,
                    R.id.widget_chip_4
                )
                settings.quickAddPresetsCents.take(4).forEachIndexed { index, cents ->
                    val chipId = chipIds[index]
                    val label = "-${PacingCalculator.formatMoney(cents, symbol, compactWhole = true)}"
                    views.setTextViewText(chipId, label)

                    val quickIntent = Intent(appContext, BudgetWidgetProvider::class.java).apply {
                        action = ACTION_QUICK_ADD
                        putExtra(EXTRA_AMOUNT_CENTS, -abs(cents))
                    }
                    views.setOnClickPendingIntent(
                        chipId,
                        PendingIntent.getBroadcast(
                            appContext,
                            200 + index,
                            quickIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }

                // + Refund chip -> Floating Numpad in positive mode
                val refundIntent = FloatingNumpadActivity.createIntent(appContext, isRefundMode = true)
                val refundPending = PendingIntent.getActivity(
                    appContext,
                    210,
                    refundIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_chip_refund, refundPending)
                views.setOnClickPendingIntent(R.id.widget_btn_plus, refundPending)

                // 6. Instant Input Row
                views.setTextViewText(R.id.widget_input_display, "${symbol}0.00")
                val spendIntent = FloatingNumpadActivity.createIntent(appContext, isRefundMode = false)
                val spendPending = PendingIntent.getActivity(
                    appContext,
                    211,
                    spendIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_input_display, spendPending)
                views.setOnClickPendingIntent(R.id.widget_btn_minus, spendPending)

                // Undo Last button with compact preview
                val latestTx = transactions.firstOrNull()
                val undoText = if (latestTx != null) {
                    val amt = PacingCalculator.formatMoney(latestTx.amountCents, symbol, showPlus = true, compactWhole = true)
                    "Undo ($amt)"
                } else {
                    "Undo"
                }
                views.setTextViewText(R.id.widget_undo_label, undoText)
                val undoIntent = Intent(appContext, BudgetWidgetProvider::class.java).apply {
                    action = ACTION_UNDO_LAST
                }
                views.setOnClickPendingIntent(
                    R.id.widget_btn_undo,
                    PendingIntent.getBroadcast(
                        appContext,
                        212,
                        undoIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )

                // Dictate Spend (Mic) -> Floating Voice Activity
                val voiceIntent = Intent(appContext, FloatingVoiceActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                views.setOnClickPendingIntent(
                    R.id.widget_btn_mic,
                    PendingIntent.getActivity(
                        appContext,
                        213,
                        voiceIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )

                // 7. Footer / Recent Log Preview (last 3 entries)
                val footerText = if (transactions.isEmpty()) {
                    "No entries yet — tap to open log →"
                } else {
                    transactions.take(3).joinToString(", ") { tx ->
                        val amt = PacingCalculator.formatMoney(abs(tx.amountCents), symbol, compactWhole = true)
                        val sign = if (tx.amountCents > 0) "+" else ""
                        "${tx.note.take(12)} $sign$amt"
                    } + " →"
                }
                views.setTextViewText(R.id.widget_recent_footer, footerText)
                views.setOnClickPendingIntent(R.id.widget_recent_footer, openLogPendingIntent)

                manager.updateAppWidget(widgetId, views)
            }.onFailure { err ->
                ErrorLogger.log("WidgetUpdate", "Error updating widget id=$widgetId", err)
            }
        }
    }
}
