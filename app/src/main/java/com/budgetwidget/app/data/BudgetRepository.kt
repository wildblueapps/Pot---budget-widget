package com.budgetwidget.app.data

import android.content.Context
import com.budgetwidget.app.logging.ErrorLogger
import com.budgetwidget.app.widget.BudgetWidgetUpdater
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import kotlin.math.abs

data class DashboardState(
    val settings: AppSettings,
    val snapshot: BudgetSnapshot,
    val transactions: List<TransactionEntity>,
    val archivedCycles: List<CycleSummaryEntity>
)

class BudgetRepository(
    private val context: Context,
    private val database: BudgetDatabase,
    val settingsStore: SettingsDataStore
) {
    private val transactionDao = database.transactionDao()
    private val cycleDao = database.cycleDao()
    private val rolloverMutex = Mutex()

    /**
     * Lazy rollover check: safe to call on every app open, widget refresh, or transaction mutation.
     * Detects when today has crossed into a new payday cycle, archives the previous cycle summary,
     * applies the selected RolloverMode, and updates DataStore atomically.
     */
    suspend fun checkAndRolloverCycleIfNeeded(today: LocalDate = LocalDate.now()): AppSettings {
        return rolloverMutex.withLock {
            val current = settingsStore.getSettings()
            val expectedBounds = PacingCalculator.computeCycleBounds(
                today = today,
                ruleType = current.paydayRuleType,
                paydayDay = current.paydayDay
            )

            // First launch initialization
            if (current.activeCycleKey.isBlank()) {
                settingsStore.updateCycleState(
                    cycleKey = expectedBounds.cycleKey,
                    startEpochDay = expectedBounds.startDate.toEpochDay(),
                    endEpochDay = expectedBounds.nextPaydayDate.toEpochDay(),
                    rolloverCents = 0L,
                    totalSavedCents = current.totalSavedCents
                )
                return@withLock settingsStore.getSettings()
            }

            // Still inside the stored cycle
            if (current.activeCycleKey == expectedBounds.cycleKey) {
                return@withLock current
            }

            // Has payday actually rolled forward (or did the user change their payday rule)?
            val oldEndDate = LocalDate.ofEpochDay(current.activeCycleEndEpochDay)
            val isNaturalRollover = !today.isBefore(oldEndDate)

            if (isNaturalRollover) {
                val oldTxs = transactionDao.getForCycle(current.activeCycleKey)
                val oldRollover = if (current.rolloverMode == RolloverMode.ROLLOVER_POT) {
                    current.activeCycleRolloverCents
                } else {
                    0L
                }
                val netSum = oldTxs.sumOf { it.amountCents }
                val totalSpent = oldTxs.filter { it.amountCents < 0 }.sumOf { abs(it.amountCents) }
                val totalRefunds = oldTxs.filter { it.amountCents > 0 }.sumOf { it.amountCents }
                val endingBalance = current.monthlyBudgetCents + oldRollover + netSum

                cycleDao.insert(
                    CycleSummaryEntity(
                        cycleKey = current.activeCycleKey,
                        startDateEpochDay = current.activeCycleStartEpochDay,
                        endDateEpochDay = current.activeCycleEndEpochDay,
                        budgetCapCents = current.monthlyBudgetCents,
                        rolloverInCents = oldRollover,
                        totalSpentCents = totalSpent,
                        totalRefundsCents = totalRefunds,
                        endingBalanceCents = endingBalance,
                        rolloverModeApplied = current.rolloverMode.name
                    )
                )

                val positiveLeftover = endingBalance.coerceAtLeast(0L)
                val nextRolloverCents = when (current.rolloverMode) {
                    RolloverMode.ROLLOVER_POT -> positiveLeftover
                    RolloverMode.RESET_ZERO, RolloverMode.MOVE_TO_SAVED -> 0L
                }
                val updatedTotalSaved = when (current.rolloverMode) {
                    RolloverMode.MOVE_TO_SAVED -> current.totalSavedCents + positiveLeftover
                    RolloverMode.RESET_ZERO, RolloverMode.ROLLOVER_POT -> current.totalSavedCents
                }

                settingsStore.updateCycleState(
                    cycleKey = expectedBounds.cycleKey,
                    startEpochDay = expectedBounds.startDate.toEpochDay(),
                    endEpochDay = expectedBounds.nextPaydayDate.toEpochDay(),
                    rolloverCents = nextRolloverCents,
                    totalSavedCents = updatedTotalSaved
                )
            } else {
                // Payday rule changed mid-cycle: re-key existing transactions in the active cycle
                val existingTxs = transactionDao.getForCycle(current.activeCycleKey)
                existingTxs.forEach { tx ->
                    transactionDao.update(tx.copy(cycleKey = expectedBounds.cycleKey))
                }
                settingsStore.updateCycleState(
                    cycleKey = expectedBounds.cycleKey,
                    startEpochDay = expectedBounds.startDate.toEpochDay(),
                    endEpochDay = expectedBounds.nextPaydayDate.toEpochDay(),
                    rolloverCents = current.activeCycleRolloverCents,
                    totalSavedCents = current.totalSavedCents
                )
            }

            settingsStore.getSettings()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDashboardState(): Flow<DashboardState> {
        val currentTxsFlow = settingsStore.settingsFlow.flatMapLatest { settings ->
            val key = settings.activeCycleKey.ifBlank {
                PacingCalculator.computeCycleBounds(
                    LocalDate.now(),
                    settings.paydayRuleType,
                    settings.paydayDay
                ).cycleKey
            }
            transactionDao.observeForCycle(key)
        }

        return combine(
            settingsStore.settingsFlow,
            currentTxsFlow,
            cycleDao.observeAll()
        ) { settings, txs, archived ->
            val snapshot = PacingCalculator.calculateSnapshot(settings, txs)
            DashboardState(
                settings = settings,
                snapshot = snapshot,
                transactions = txs,
                archivedCycles = archived
            )
        }
    }

    suspend fun addTransaction(
        amountCents: Long,
        note: String,
        source: TransactionSource
    ): Long {
        val settings = checkAndRolloverCycleIfNeeded()
        val id = transactionDao.insert(
            TransactionEntity(
                amountCents = amountCents,
                note = note.trim().ifBlank { defaultNoteFor(source, amountCents > 0) },
                source = source,
                cycleKey = settings.activeCycleKey,
                timestampMillis = System.currentTimeMillis()
            )
        )
        refreshWidgetsSafely()
        return id
    }

    suspend fun updateTransaction(entity: TransactionEntity) {
        transactionDao.update(entity)
        refreshWidgetsSafely()
    }

    suspend fun deleteTransaction(entity: TransactionEntity) {
        transactionDao.delete(entity)
        refreshWidgetsSafely()
    }

    suspend fun undoLastTransaction(): TransactionEntity? {
        val settings = checkAndRolloverCycleIfNeeded()
        val latest = transactionDao.getLatestForCycle(settings.activeCycleKey) ?: return null
        transactionDao.deleteById(latest.id)
        refreshWidgetsSafely()
        return latest
    }

    suspend fun getWidgetSnapshot(): Triple<AppSettings, BudgetSnapshot, List<TransactionEntity>> {
        val settings = checkAndRolloverCycleIfNeeded()
        val txs = transactionDao.getForCycle(settings.activeCycleKey)
        val snapshot = PacingCalculator.calculateSnapshot(settings, txs)
        return Triple(settings, snapshot, txs)
    }

    suspend fun refreshWidgetsSafely() {
        runCatching {
            BudgetWidgetUpdater.updateAllWidgets(context)
        }.onFailure { err ->
            ErrorLogger.log("WidgetRefresh", "Failed to refresh home screen widget", err)
        }
    }

    private fun defaultNoteFor(source: TransactionSource, isRefund: Boolean): String {
        if (isRefund) return "Refund"
        return when (source) {
            TransactionSource.QUICK_ADD -> "Quick spend"
            TransactionSource.VOICE -> "Voice spend"
            TransactionSource.NOTIFICATION -> "Card payment"
            TransactionSource.REFUND -> "Refund"
            TransactionSource.MANUAL -> "Spend"
        }
    }
}
