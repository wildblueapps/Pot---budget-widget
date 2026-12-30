package com.budgetwidget.app

import android.app.Application
import com.budgetwidget.app.data.BudgetDatabase
import com.budgetwidget.app.data.BudgetRepository
import com.budgetwidget.app.data.SettingsDataStore
import com.budgetwidget.app.logging.ErrorLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BudgetApplication : Application() {

    lateinit var database: BudgetDatabase
        private set

    lateinit var settingsDataStore: SettingsDataStore
        private set

    lateinit var repository: BudgetRepository
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        database = BudgetDatabase.getInstance(this)
        ErrorLogger.init(this, database)

        settingsDataStore = SettingsDataStore(this)
        repository = BudgetRepository(
            context = this,
            database = database,
            settingsStore = settingsDataStore
        )

        appScope.launch {
            runCatching {
                repository.checkAndRolloverCycleIfNeeded()
                repository.refreshWidgetsSafely()
            }.onFailure { err ->
                ErrorLogger.log("AppInit", "Error during startup cycle check", err)
            }
        }
    }
}
