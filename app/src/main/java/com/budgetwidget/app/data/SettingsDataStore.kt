package com.budgetwidget.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.budgetDataStore: DataStore<Preferences> by preferencesDataStore(name = "budget_settings")

enum class PaydayRuleType {
    FIXED_DAY,
    LAST_FRIDAY
}

enum class RolloverMode(val label: String, val description: String) {
    RESET_ZERO("Reset to zero", "Start fresh each payday and discard any leftover balance"),
    ROLLOVER_POT("Roll over into next pot", "Add positive leftover balance to next cycle's spending cap"),
    MOVE_TO_SAVED("Move to Total Saved", "Sweep leftover balance into your cumulative Total Saved pot")
}

enum class AccentPreset(val label: String, val hex: Long) {
    EMERALD("Emerald", 0xFF22C55E),
    INDIGO("Indigo", 0xFF6366F1),
    CYAN("Cyan", 0xFF06B6D4),
    AMBER("Amber", 0xFFF59E0B),
    ROSE("Rose", 0xFFF43F5E)
}

enum class AppThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

data class AppSettings(
    val monthlyBudgetCents: Long = 80000L, // £800.00
    val currencySymbol: String = "£",
    val paydayRuleType: PaydayRuleType = PaydayRuleType.FIXED_DAY,
    val paydayDay: Int = 25,
    val rolloverMode: RolloverMode = RolloverMode.RESET_ZERO,
    val totalSavedCents: Long = 0L,
    val activeCycleKey: String = "",
    val activeCycleStartEpochDay: Long = 0L,
    val activeCycleEndEpochDay: Long = 0L,
    val activeCycleRolloverCents: Long = 0L,
    val quickAddPresetsCents: List<Long> = listOf(350L, 500L, 1000L, 2000L),
    val widgetOpacity: Float = 0.80f, // #CC = 204/255 = 0.80
    val accentPreset: AccentPreset = AccentPreset.EMERALD,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val voiceAutoSave: Boolean = false,
    val notifListenerEnabled: Boolean = false,
    val notifAutoDeduct: Boolean = false,
    val notifDuplicateWindowMinutes: Int = 3,
    val monitoredPackages: Set<String> = DEFAULT_MONITORED_PACKAGES,
    val githubRepo: String = DEFAULT_GITHUB_REPO,
    val lastUpdateCheckMillis: Long = 0L
) {
    companion object {
        const val DEFAULT_GITHUB_REPO = "owner/budget-widget"

        val DEFAULT_MONITORED_PACKAGES = setOf(
            "com.google.android.apps.walletnfcrel",
            "com.barclays.android.barclaysmobilebanking",
            "com.chase.intl",
            "com.americanexpress.android.acctsvcs.uk",
            "co.uk.getmondo",
            "com.starlingbank.android"
        )
    }
}

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val MONTHLY_BUDGET_CENTS = longPreferencesKey("monthly_budget_cents")
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val PAYDAY_RULE_TYPE = stringPreferencesKey("payday_rule_type")
        val PAYDAY_DAY = intPreferencesKey("payday_day")
        val ROLLOVER_MODE = stringPreferencesKey("rollover_mode")
        val TOTAL_SAVED_CENTS = longPreferencesKey("total_saved_cents")
        val ACTIVE_CYCLE_KEY = stringPreferencesKey("active_cycle_key")
        val ACTIVE_CYCLE_START = longPreferencesKey("active_cycle_start")
        val ACTIVE_CYCLE_END = longPreferencesKey("active_cycle_end")
        val ACTIVE_CYCLE_ROLLOVER = longPreferencesKey("active_cycle_rollover")
        val QUICK_ADD_1 = longPreferencesKey("quick_add_1")
        val QUICK_ADD_2 = longPreferencesKey("quick_add_2")
        val QUICK_ADD_3 = longPreferencesKey("quick_add_3")
        val QUICK_ADD_4 = longPreferencesKey("quick_add_4")
        val WIDGET_OPACITY = floatPreferencesKey("widget_opacity")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val VOICE_AUTO_SAVE = booleanPreferencesKey("voice_auto_save")
        val NOTIF_LISTENER_ENABLED = booleanPreferencesKey("notif_listener_enabled")
        val NOTIF_AUTO_DEDUCT = booleanPreferencesKey("notif_auto_deduct")
        val NOTIF_DUPLICATE_WINDOW_MIN = intPreferencesKey("notif_duplicate_window_min")
        val MONITORED_PACKAGES = stringSetPreferencesKey("monitored_packages")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
    }

    val settingsFlow: Flow<AppSettings> = context.budgetDataStore.data.map { prefs ->
        mapPreferences(prefs)
    }

    suspend fun getSettings(): AppSettings = mapPreferences(context.budgetDataStore.data.first())

    private fun mapPreferences(prefs: Preferences): AppSettings {
        val ruleType = runCatching {
            PaydayRuleType.valueOf(prefs[Keys.PAYDAY_RULE_TYPE] ?: PaydayRuleType.FIXED_DAY.name)
        }.getOrDefault(PaydayRuleType.FIXED_DAY)

        val rollover = runCatching {
            RolloverMode.valueOf(prefs[Keys.ROLLOVER_MODE] ?: RolloverMode.RESET_ZERO.name)
        }.getOrDefault(RolloverMode.RESET_ZERO)

        val accent = runCatching {
            AccentPreset.valueOf(prefs[Keys.ACCENT_PRESET] ?: AccentPreset.EMERALD.name)
        }.getOrDefault(AccentPreset.EMERALD)

        val theme = runCatching {
            AppThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: AppThemeMode.DARK.name)
        }.getOrDefault(AppThemeMode.DARK)

        return AppSettings(
            monthlyBudgetCents = prefs[Keys.MONTHLY_BUDGET_CENTS] ?: 80000L,
            currencySymbol = prefs[Keys.CURRENCY_SYMBOL] ?: "£",
            paydayRuleType = ruleType,
            paydayDay = (prefs[Keys.PAYDAY_DAY] ?: 25).coerceIn(1, 31),
            rolloverMode = rollover,
            totalSavedCents = prefs[Keys.TOTAL_SAVED_CENTS] ?: 0L,
            activeCycleKey = prefs[Keys.ACTIVE_CYCLE_KEY] ?: "",
            activeCycleStartEpochDay = prefs[Keys.ACTIVE_CYCLE_START] ?: 0L,
            activeCycleEndEpochDay = prefs[Keys.ACTIVE_CYCLE_END] ?: 0L,
            activeCycleRolloverCents = prefs[Keys.ACTIVE_CYCLE_ROLLOVER] ?: 0L,
            quickAddPresetsCents = listOf(
                prefs[Keys.QUICK_ADD_1] ?: 350L,
                prefs[Keys.QUICK_ADD_2] ?: 500L,
                prefs[Keys.QUICK_ADD_3] ?: 1000L,
                prefs[Keys.QUICK_ADD_4] ?: 2000L
            ),
            widgetOpacity = (prefs[Keys.WIDGET_OPACITY] ?: 0.80f).coerceIn(0.35f, 1.0f),
            accentPreset = accent,
            themeMode = theme,
            voiceAutoSave = prefs[Keys.VOICE_AUTO_SAVE] ?: false,
            notifListenerEnabled = prefs[Keys.NOTIF_LISTENER_ENABLED] ?: false,
            notifAutoDeduct = prefs[Keys.NOTIF_AUTO_DEDUCT] ?: false,
            notifDuplicateWindowMinutes = (prefs[Keys.NOTIF_DUPLICATE_WINDOW_MIN] ?: 3).coerceIn(1, 15),
            monitoredPackages = prefs[Keys.MONITORED_PACKAGES] ?: AppSettings.DEFAULT_MONITORED_PACKAGES,
            githubRepo = prefs[Keys.GITHUB_REPO] ?: AppSettings.DEFAULT_GITHUB_REPO,
            lastUpdateCheckMillis = prefs[Keys.LAST_UPDATE_CHECK] ?: 0L
        )
    }

    suspend fun updateBudgetSettings(
        monthlyBudgetCents: Long,
        currencySymbol: String,
        paydayRuleType: PaydayRuleType,
        paydayDay: Int,
        rolloverMode: RolloverMode
    ) {
        context.budgetDataStore.edit { prefs ->
            prefs[Keys.MONTHLY_BUDGET_CENTS] = monthlyBudgetCents.coerceAtLeast(100L)
            prefs[Keys.CURRENCY_SYMBOL] = currencySymbol.ifBlank { "£" }.take(4)
            prefs[Keys.PAYDAY_RULE_TYPE] = paydayRuleType.name
            prefs[Keys.PAYDAY_DAY] = paydayDay.coerceIn(1, 31)
            prefs[Keys.ROLLOVER_MODE] = rolloverMode.name
        }
    }

    suspend fun updateCycleState(
        cycleKey: String,
        startEpochDay: Long,
        endEpochDay: Long,
        rolloverCents: Long,
        totalSavedCents: Long
    ) {
        context.budgetDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_CYCLE_KEY] = cycleKey
            prefs[Keys.ACTIVE_CYCLE_START] = startEpochDay
            prefs[Keys.ACTIVE_CYCLE_END] = endEpochDay
            prefs[Keys.ACTIVE_CYCLE_ROLLOVER] = rolloverCents
            prefs[Keys.TOTAL_SAVED_CENTS] = totalSavedCents
        }
    }

    suspend fun updateQuickAddPresets(presetsCents: List<Long>) {
        if (presetsCents.size != 4) return
        context.budgetDataStore.edit { prefs ->
            prefs[Keys.QUICK_ADD_1] = presetsCents[0].coerceAtLeast(10L)
            prefs[Keys.QUICK_ADD_2] = presetsCents[1].coerceAtLeast(10L)
            prefs[Keys.QUICK_ADD_3] = presetsCents[2].coerceAtLeast(10L)
            prefs[Keys.QUICK_ADD_4] = presetsCents[3].coerceAtLeast(10L)
        }
    }

    suspend fun updateAppearance(
        widgetOpacity: Float,
        accentPreset: AccentPreset,
        themeMode: AppThemeMode
    ) {
        context.budgetDataStore.edit { prefs ->
            prefs[Keys.WIDGET_OPACITY] = widgetOpacity.coerceIn(0.35f, 1.0f)
            prefs[Keys.ACCENT_PRESET] = accentPreset.name
            prefs[Keys.THEME_MODE] = themeMode.name
        }
    }

    suspend fun updateVoiceAutoSave(autoSave: Boolean) {
        context.budgetDataStore.edit { prefs ->
            prefs[Keys.VOICE_AUTO_SAVE] = autoSave
        }
    }

    suspend fun updateNotificationSettings(
        enabled: Boolean,
        autoDeduct: Boolean,
        duplicateWindowMinutes: Int,
        monitoredPackages: Set<String>
    ) {
        context.budgetDataStore.edit { prefs ->
            prefs[Keys.NOTIF_LISTENER_ENABLED] = enabled
            prefs[Keys.NOTIF_AUTO_DEDUCT] = autoDeduct
            prefs[Keys.NOTIF_DUPLICATE_WINDOW_MIN] = duplicateWindowMinutes.coerceIn(1, 15)
            prefs[Keys.MONITORED_PACKAGES] = monitoredPackages
        }
    }

    suspend fun updateGitHubRepo(repo: String) {
        context.budgetDataStore.edit { prefs ->
            prefs[Keys.GITHUB_REPO] = repo.trim().ifBlank { AppSettings.DEFAULT_GITHUB_REPO }
        }
    }

    suspend fun updateLastUpdateCheck(timestampMillis: Long) {
        context.budgetDataStore.edit { prefs ->
            prefs[Keys.LAST_UPDATE_CHECK] = timestampMillis
        }
    }
}
