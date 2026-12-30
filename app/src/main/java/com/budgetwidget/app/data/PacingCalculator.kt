package com.budgetwidget.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

enum class PacingStatus(val label: String) {
    ON_TRACK("On Track"),
    CAUTION("Caution"),
    DANGER("Over Pace")
}

data class CycleBounds(
    val cycleKey: String,
    val startDate: LocalDate,
    val nextPaydayDate: LocalDate
) {
    val totalDays: Int
        get() = ChronoUnit.DAYS.between(startDate, nextPaydayDate).toInt().coerceAtLeast(1)
}

data class BudgetSnapshot(
    val cycleBounds: CycleBounds,
    val budgetCapCents: Long,
    val rolloverCents: Long,
    val totalAvailablePotCents: Long,
    val netTransactionsCents: Long,
    val totalSpentCents: Long,
    val totalRefundsCents: Long,
    val remainingCents: Long,
    val totalDaysInCycle: Int,
    val daysElapsed: Int,
    val daysLeft: Int,
    val dailySafeCents: Long,
    val paceFraction: Float,
    val spendFraction: Float,
    val status: PacingStatus,
    val nextPaydayFormatted: String
)

object PacingCalculator {

    private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
    private val keyFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    /**
     * Resolves the payday date for a specific YearMonth, clamping fixed days (e.g. 31st -> 28/29 Feb)
     * or computing the last Friday of that month.
     */
    fun paydayForMonth(yearMonth: YearMonth, ruleType: PaydayRuleType, paydayDay: Int): LocalDate {
        return when (ruleType) {
            PaydayRuleType.FIXED_DAY -> {
                val clampedDay = paydayDay.coerceIn(1, yearMonth.lengthOfMonth())
                yearMonth.atDay(clampedDay)
            }
            PaydayRuleType.LAST_FRIDAY -> {
                yearMonth.atEndOfMonth().with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY))
            }
        }
    }

    /**
     * Computes the active cycle [startDate, nextPaydayDate) containing `today`.
     */
    fun computeCycleBounds(
        today: LocalDate,
        ruleType: PaydayRuleType,
        paydayDay: Int
    ): CycleBounds {
        val currentMonth = YearMonth.from(today)
        val thisMonthPayday = paydayForMonth(currentMonth, ruleType, paydayDay)

        val startDate: LocalDate
        val nextPayday: LocalDate

        if (!today.isBefore(thisMonthPayday)) {
            startDate = thisMonthPayday
            nextPayday = paydayForMonth(currentMonth.plusMonths(1), ruleType, paydayDay)
        } else {
            startDate = paydayForMonth(currentMonth.minusMonths(1), ruleType, paydayDay)
            nextPayday = thisMonthPayday
        }

        return CycleBounds(
            cycleKey = "${startDate.format(keyFormatter)}_${nextPayday.format(keyFormatter)}",
            startDate = startDate,
            nextPaydayDate = nextPayday
        )
    }

    fun calculateSnapshot(
        settings: AppSettings,
        transactions: List<TransactionEntity>,
        today: LocalDate = LocalDate.now()
    ): BudgetSnapshot {
        val bounds = computeCycleBounds(today, settings.paydayRuleType, settings.paydayDay)
        val rollover = if (settings.rolloverMode == RolloverMode.ROLLOVER_POT) {
            settings.activeCycleRolloverCents
        } else {
            0L
        }

        val totalPotCents = (settings.monthlyBudgetCents + rollover).coerceAtLeast(1L)
        val netTransactionsCents = transactions.sumOf { it.amountCents }
        val totalSpentCents = transactions.filter { it.amountCents < 0 }.sumOf { abs(it.amountCents) }
        val totalRefundsCents = transactions.filter { it.amountCents > 0 }.sumOf { it.amountCents }

        val remainingCents = settings.monthlyBudgetCents + rollover + netTransactionsCents

        val totalDays = bounds.totalDays
        val rawDaysElapsed = ChronoUnit.DAYS.between(bounds.startDate, today).toInt() + 1
        val daysElapsed = rawDaysElapsed.coerceIn(1, totalDays)
        val daysLeft = ChronoUnit.DAYS.between(today, bounds.nextPaydayDate).toInt().coerceAtLeast(1)

        val dailySafeCents = if (remainingCents > 0) {
            remainingCents / daysLeft
        } else {
            0L
        }

        val paceFraction = (daysElapsed.toFloat() / totalDays.toFloat()).coerceIn(0f, 1f)
        val netUsedCents = max(0L, totalPotCents - remainingCents)
        val spendFraction = (netUsedCents.toFloat() / totalPotCents.toFloat()).coerceAtLeast(0f)

        val delta = spendFraction - paceFraction
        val status = when {
            remainingCents <= 0L || delta > 0.15f -> PacingStatus.DANGER
            delta > 0f -> PacingStatus.CAUTION
            else -> PacingStatus.ON_TRACK
        }

        return BudgetSnapshot(
            cycleBounds = bounds,
            budgetCapCents = settings.monthlyBudgetCents,
            rolloverCents = rollover,
            totalAvailablePotCents = totalPotCents,
            netTransactionsCents = netTransactionsCents,
            totalSpentCents = totalSpentCents,
            totalRefundsCents = totalRefundsCents,
            remainingCents = remainingCents,
            totalDaysInCycle = totalDays,
            daysElapsed = daysElapsed,
            daysLeft = daysLeft,
            dailySafeCents = dailySafeCents,
            paceFraction = paceFraction,
            spendFraction = spendFraction,
            status = status,
            nextPaydayFormatted = bounds.nextPaydayDate.format(shortDateFormatter)
        )
    }

    fun formatMoney(amountCents: Long, symbol: String, showPlus: Boolean = false, compactWhole: Boolean = false): String {
        val negative = amountCents < 0
        val absCents = abs(amountCents)
        val whole = absCents / 100
        val frac = absCents % 100
        val prefix = when {
            negative -> "-$symbol"
            showPlus && amountCents > 0 -> "+$symbol"
            else -> symbol
        }
        return if (compactWhole && frac == 0L) {
            "$prefix$whole"
        } else {
            String.format(Locale.UK, "%s%d.%02d", prefix, whole, frac)
        }
    }
}
