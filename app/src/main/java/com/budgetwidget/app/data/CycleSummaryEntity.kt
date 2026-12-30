package com.budgetwidget.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cycles")
data class CycleSummaryEntity(
    @PrimaryKey
    val cycleKey: String,
    val startDateEpochDay: Long,
    val endDateEpochDay: Long,
    val budgetCapCents: Long,
    val rolloverInCents: Long,
    val totalSpentCents: Long,
    val totalRefundsCents: Long,
    val endingBalanceCents: Long,
    val rolloverModeApplied: String,
    val archivedAtMillis: Long = System.currentTimeMillis()
)
