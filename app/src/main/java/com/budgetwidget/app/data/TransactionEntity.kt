package com.budgetwidget.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class TransactionSource(val label: String) {
    MANUAL("Manual"),
    QUICK_ADD("QuickAdd"),
    VOICE("Voice"),
    NOTIFICATION("Notification"),
    REFUND("Refund")
}

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    /**
     * Amount in minor currency units (pence/cents).
     * Negative values represent expenses; positive values represent refunds/income.
     */
    val amountCents: Long,
    val note: String,
    val source: TransactionSource,
    val cycleKey: String,
    val timestampMillis: Long = System.currentTimeMillis()
)
