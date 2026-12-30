package com.budgetwidget.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "error_logs")
data class ErrorLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestampMillis: Long = System.currentTimeMillis(),
    val appVersion: String,
    val androidSdk: Int,
    val tag: String,
    val threadName: String,
    val message: String,
    val stackTrace: String,
    val isFatal: Boolean = false
)
