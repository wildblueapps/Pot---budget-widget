package com.budgetwidget.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class BudgetTypeConverters {
    @TypeConverter
    fun fromSource(source: TransactionSource): String = source.name

    @TypeConverter
    fun toSource(value: String): TransactionSource =
        runCatching { TransactionSource.valueOf(value) }.getOrDefault(TransactionSource.MANUAL)
}

@Database(
    entities = [
        TransactionEntity::class,
        CycleSummaryEntity::class,
        ErrorLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(BudgetTypeConverters::class)
abstract class BudgetDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun cycleDao(): CycleDao
    abstract fun errorLogDao(): ErrorLogDao

    companion object {
        @Volatile
        private var INSTANCE: BudgetDatabase? = null

        fun getInstance(context: Context): BudgetDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BudgetDatabase::class.java,
                    "budget_widget.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
