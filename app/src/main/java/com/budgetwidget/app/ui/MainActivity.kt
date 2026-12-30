package com.budgetwidget.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.budgetwidget.app.overlay.FloatingNumpadActivity
import com.budgetwidget.app.overlay.FloatingVoiceActivity
import com.budgetwidget.app.ui.screens.ErrorLogsScreen
import com.budgetwidget.app.ui.screens.SettingsScreen
import com.budgetwidget.app.ui.screens.TransactionLogScreen
import com.budgetwidget.app.ui.theme.BudgetWidgetTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var currentRoute by mutableStateOf(DEST_LOG)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyIntentRoute(intent)
        viewModel.onAppOpened()

        setContent {
            val dashboard by viewModel.dashboardState.collectAsStateWithLifecycle()
            val errorLogs by viewModel.errorLogs.collectAsStateWithLifecycle()
            val updateState by viewModel.updateState.collectAsStateWithLifecycle()
            val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsStateWithLifecycle()
            val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()

            BudgetWidgetTheme(
                themeMode = dashboard.settings.themeMode,
                accentPreset = dashboard.settings.accentPreset
            ) {
                when (currentRoute) {
                    DEST_SETTINGS -> SettingsScreen(
                        settings = dashboard.settings,
                        errorLogCount = errorLogs.size,
                        updateState = updateState,
                        isCheckingUpdate = isCheckingUpdate,
                        downloadProgress = downloadProgress,
                        onBack = { currentRoute = DEST_LOG },
                        onSaveBudget = viewModel::saveBudgetSettings,
                        onSaveQuickAdd = viewModel::saveQuickAddPresets,
                        onSaveAppearance = viewModel::saveAppearance,
                        onSaveVoiceAutoSave = viewModel::saveVoiceAutoSave,
                        onSaveNotifications = viewModel::saveNotificationSettings,
                        onSaveGitHubRepo = viewModel::saveGitHubRepo,
                        onCheckForUpdates = { viewModel.checkForUpdates(silent = false) },
                        onDownloadUpdate = viewModel::downloadAndInstall,
                        onOpenErrorLogs = { currentRoute = DEST_ERROR_LOGS }
                    )

                    DEST_ERROR_LOGS -> ErrorLogsScreen(
                        logs = errorLogs,
                        onBack = { currentRoute = DEST_SETTINGS },
                        onClearAll = viewModel::clearErrorLogs
                    )

                    else -> TransactionLogScreen(
                        state = dashboard,
                        onOpenSettings = { currentRoute = DEST_SETTINGS },
                        onOpenNumpad = {
                            startActivity(FloatingNumpadActivity.createIntent(this, isRefundMode = false))
                        },
                        onOpenVoice = {
                            startActivity(Intent(this, FloatingVoiceActivity::class.java))
                        },
                        onUpdateTransaction = viewModel::updateTransaction,
                        onDeleteTransaction = viewModel::deleteTransaction
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyIntentRoute(intent)
        viewModel.onAppOpened()
    }

    private fun applyIntentRoute(intent: Intent?) {
        val dest = intent?.getStringExtra(EXTRA_START_DESTINATION)
        if (dest == DEST_SETTINGS || dest == DEST_LOG) {
            currentRoute = dest
        }
    }

    companion object {
        const val EXTRA_START_DESTINATION = "extra_start_destination"
        const val DEST_LOG = "log"
        const val DEST_SETTINGS = "settings"
        const val DEST_ERROR_LOGS = "error_logs"
    }
}
