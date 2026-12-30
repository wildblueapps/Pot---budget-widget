package com.budgetwidget.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.budgetwidget.app.BudgetApplication
import com.budgetwidget.app.data.AccentPreset
import com.budgetwidget.app.data.AppSettings
import com.budgetwidget.app.data.AppThemeMode
import com.budgetwidget.app.data.DashboardState
import com.budgetwidget.app.data.ErrorLogEntity
import com.budgetwidget.app.data.PacingCalculator
import com.budgetwidget.app.data.PaydayRuleType
import com.budgetwidget.app.data.RolloverMode
import com.budgetwidget.app.data.TransactionEntity
import com.budgetwidget.app.data.TransactionSource
import com.budgetwidget.app.logging.ErrorLogger
import com.budgetwidget.app.updater.GitHubUpdater
import com.budgetwidget.app.updater.UpdateCheckResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as BudgetApplication
    private val repository = app.repository
    private val settingsStore = app.settingsDataStore

    val dashboardState: StateFlow<DashboardState> = repository.observeDashboardState()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DashboardState(
                settings = AppSettings(),
                snapshot = PacingCalculator.calculateSnapshot(AppSettings(), emptyList()),
                transactions = emptyList(),
                archivedCycles = emptyList()
            )
        )

    val errorLogs: StateFlow<List<ErrorLogEntity>> = ErrorLogger.observeLogs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _updateState = MutableStateFlow<UpdateCheckResult?>(null)
    val updateState: StateFlow<UpdateCheckResult?> = _updateState.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Float?>(null)
    val downloadProgress: StateFlow<Float?> = _downloadProgress.asStateFlow()

    fun onAppOpened() {
        viewModelScope.launch {
            val settings = repository.checkAndRolloverCycleIfNeeded()
            repository.refreshWidgetsSafely()
            if (GitHubUpdater.shouldRunAutoCheck(settings.lastUpdateCheckMillis)) {
                checkForUpdates(silent = true)
            }
        }
    }

    fun addTransaction(amountCents: Long, note: String, source: TransactionSource) {
        viewModelScope.launch {
            repository.addTransaction(amountCents, note, source)
        }
    }

    fun updateTransaction(entity: TransactionEntity) {
        viewModelScope.launch {
            repository.updateTransaction(entity)
        }
    }

    fun deleteTransaction(entity: TransactionEntity) {
        viewModelScope.launch {
            repository.deleteTransaction(entity)
        }
    }

    fun saveBudgetSettings(
        monthlyBudgetCents: Long,
        currencySymbol: String,
        paydayRuleType: PaydayRuleType,
        paydayDay: Int,
        rolloverMode: RolloverMode
    ) {
        viewModelScope.launch {
            settingsStore.updateBudgetSettings(
                monthlyBudgetCents = monthlyBudgetCents,
                currencySymbol = currencySymbol,
                paydayRuleType = paydayRuleType,
                paydayDay = paydayDay,
                rolloverMode = rolloverMode
            )
            repository.checkAndRolloverCycleIfNeeded()
            repository.refreshWidgetsSafely()
        }
    }

    fun saveQuickAddPresets(presetsCents: List<Long>) {
        viewModelScope.launch {
            settingsStore.updateQuickAddPresets(presetsCents)
            repository.refreshWidgetsSafely()
        }
    }

    fun saveAppearance(widgetOpacity: Float, accentPreset: AccentPreset, themeMode: AppThemeMode) {
        viewModelScope.launch {
            settingsStore.updateAppearance(widgetOpacity, accentPreset, themeMode)
            repository.refreshWidgetsSafely()
        }
    }

    fun saveVoiceAutoSave(autoSave: Boolean) {
        viewModelScope.launch {
            settingsStore.updateVoiceAutoSave(autoSave)
        }
    }

    fun saveNotificationSettings(
        enabled: Boolean,
        autoDeduct: Boolean,
        duplicateWindowMinutes: Int,
        monitoredPackages: Set<String>
    ) {
        viewModelScope.launch {
            settingsStore.updateNotificationSettings(
                enabled = enabled,
                autoDeduct = autoDeduct,
                duplicateWindowMinutes = duplicateWindowMinutes,
                monitoredPackages = monitoredPackages
            )
        }
    }

    fun saveGitHubRepo(repo: String) {
        viewModelScope.launch {
            settingsStore.updateGitHubRepo(repo)
        }
    }

    fun checkForUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            if (_isCheckingUpdate.value) return@launch
            _isCheckingUpdate.value = true
            val settings = settingsStore.getSettings()
            val result = GitHubUpdater.checkForUpdate(settings.githubRepo)
            settingsStore.updateLastUpdateCheck(System.currentTimeMillis())
            if (!silent || result is UpdateCheckResult.UpdateAvailable) {
                _updateState.value = result
            }
            _isCheckingUpdate.value = false
        }
    }

    fun downloadAndInstall(apkUrl: String) {
        viewModelScope.launch {
            _downloadProgress.value = 0f
            val res = GitHubUpdater.downloadAndInstallApk(
                context = app,
                downloadUrl = apkUrl,
                onProgress = { progress -> _downloadProgress.value = progress }
            )
            _downloadProgress.value = null
            if (res.isFailure) {
                _updateState.value = UpdateCheckResult.Error(
                    res.exceptionOrNull()?.message ?: "Failed to download APK update."
                )
            }
        }
    }

    fun clearErrorLogs() {
        viewModelScope.launch {
            ErrorLogger.clearAll()
        }
    }
}
