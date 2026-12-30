package com.budgetwidget.app.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.budgetwidget.app.BuildConfig
import com.budgetwidget.app.data.AccentPreset
import com.budgetwidget.app.data.AppSettings
import com.budgetwidget.app.data.AppThemeMode
import com.budgetwidget.app.data.PacingCalculator
import com.budgetwidget.app.data.PaydayRuleType
import com.budgetwidget.app.data.RolloverMode
import com.budgetwidget.app.service.BankNotificationParser
import com.budgetwidget.app.updater.UpdateCheckResult
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private data class FinanceAppEntry(
    val packageName: String,
    val displayName: String,
    val isInstalled: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    errorLogCount: Int,
    updateState: UpdateCheckResult?,
    isCheckingUpdate: Boolean,
    downloadProgress: Float?,
    onBack: () -> Unit,
    onSaveBudget: (Long, String, PaydayRuleType, Int, RolloverMode) -> Unit,
    onSaveQuickAdd: (List<Long>) -> Unit,
    onSaveAppearance: (Float, AccentPreset, AppThemeMode) -> Unit,
    onSaveVoiceAutoSave: (Boolean) -> Unit,
    onSaveNotifications: (Boolean, Boolean, Int, Set<String>) -> Unit,
    onSaveGitHubRepo: (String) -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadUpdate: (String) -> Unit,
    onOpenErrorLogs: () -> Unit
) {
    val context = LocalContext.current

    // Local editable state initialized from settings
    var budgetText by remember(settings.monthlyBudgetCents) {
        mutableStateOf(String.format(Locale.UK, "%.2f", settings.monthlyBudgetCents / 100.0))
    }
    var currencySymbol by remember(settings.currencySymbol) { mutableStateOf(settings.currencySymbol) }
    var paydayRule by remember(settings.paydayRuleType) { mutableStateOf(settings.paydayRuleType) }
    var paydayDayText by remember(settings.paydayDay) { mutableStateOf(settings.paydayDay.toString()) }
    var rolloverMode by remember(settings.rolloverMode) { mutableStateOf(settings.rolloverMode) }

    var quickChips by remember(settings.quickAddPresetsCents) {
        mutableStateOf(settings.quickAddPresetsCents.map { String.format(Locale.UK, "%.2f", it / 100.0) })
    }

    var widgetOpacity by remember(settings.widgetOpacity) { mutableFloatStateOf(settings.widgetOpacity) }
    var accentPreset by remember(settings.accentPreset) { mutableStateOf(settings.accentPreset) }
    var themeMode by remember(settings.themeMode) { mutableStateOf(settings.themeMode) }

    var voiceAutoSave by remember(settings.voiceAutoSave) { mutableStateOf(settings.voiceAutoSave) }

    var notifEnabled by remember(settings.notifListenerEnabled) { mutableStateOf(settings.notifListenerEnabled) }
    var notifAutoDeduct by remember(settings.notifAutoDeduct) { mutableStateOf(settings.notifAutoDeduct) }
    var dupWindowMin by remember(settings.notifDuplicateWindowMinutes) { mutableIntStateOf(settings.notifDuplicateWindowMinutes) }
    var monitoredPackages by remember(settings.monitoredPackages) { mutableStateOf(settings.monitoredPackages) }

    var parserTestInput by remember { mutableStateOf("Barclays: You spent £4.50 at Tesco Express") }
    var repoSlug by remember(settings.githubRepo) { mutableStateOf(settings.githubRepo) }

    val knownFinanceApps = remember(context) {
        val known = listOf(
            "com.google.android.apps.walletnfcrel" to "Google Wallet",
            "com.barclays.android.barclaysmobilebanking" to "Barclays",
            "com.chase.intl" to "Chase UK",
            "com.americanexpress.android.acctsvcs.uk" to "American Express",
            "co.uk.getmondo" to "Monzo",
            "com.starlingbank.android" to "Starling Bank",
            "com.revolut.revolut" to "Revolut",
            "com.grppl.android.shell.CMBlloydsTSB73" to "Lloyds Bank",
            "uk.co.hsbc.hsbcukmobilebanking" to "HSBC UK",
            "com.rbs.mobile.android.natwest" to "NatWest"
        )
        known.map { (pkg, name) ->
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
            FinanceAppEntry(pkg, name, installed)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Budget, Currency & Payday Cycle
            SettingsSection(title = "Budget & Payday Cycle") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = budgetText,
                        onValueChange = { budgetText = it },
                        label = { Text("Monthly Cap") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = currencySymbol,
                        onValueChange = { currencySymbol = it.take(4) },
                        label = { Text("Symbol") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("£", "$", "€", "kr").forEach { sym ->
                        OutlinedButton(
                            onClick = { currencySymbol = sym },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(sym, fontWeight = if (currencySymbol == sym) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }

                Text("Payday Reset Rule", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = paydayRule == PaydayRuleType.FIXED_DAY,
                        onClick = { paydayRule = PaydayRuleType.FIXED_DAY }
                    )
                    Text("Specific day of month (clamps in short months)", fontSize = 13.sp)
                }
                if (paydayRule == PaydayRuleType.FIXED_DAY) {
                    OutlinedTextField(
                        value = paydayDayText,
                        onValueChange = { paydayDayText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Payday day (1–31)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = paydayRule == PaydayRuleType.LAST_FRIDAY,
                        onClick = { paydayRule = PaydayRuleType.LAST_FRIDAY }
                    )
                    Text("Last Friday of the month", fontSize = 13.sp)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Text("Cycle Reset Rollover Mode", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                RolloverMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { rolloverMode = mode }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = rolloverMode == mode, onClick = { rolloverMode = mode })
                        Column {
                            Text(mode.label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(mode.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Button(
                    onClick = {
                        val capCents = ((budgetText.toDoubleOrNull() ?: 800.0) * 100.0).roundToLong().coerceAtLeast(100L)
                        val day = (paydayDayText.toIntOrNull() ?: 25).coerceIn(1, 31)
                        onSaveBudget(capCents, currencySymbol.ifBlank { "£" }, paydayRule, day, rolloverMode)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Budget & Cycle Settings")
                }
            }

            // 2. Quick-Add Presets
            SettingsSection(title = "Widget Quick-Add Chips") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    quickChips.forEachIndexed { idx, value ->
                        OutlinedTextField(
                            value = value,
                            onValueChange = { updated ->
                                quickChips = quickChips.toMutableList().also { it[idx] = updated }
                            },
                            label = { Text("#${idx + 1}") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Button(
                    onClick = {
                        val parsed = quickChips.map {
                            ((it.toDoubleOrNull() ?: 5.0) * 100.0).roundToLong().coerceAtLeast(10L)
                        }
                        onSaveQuickAdd(parsed)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Update Widget Chips")
                }
            }

            // 3. Appearance & Widget Glass Opacity
            SettingsSection(title = "Widget Glass & Theme") {
                Text(
                    text = "Widget Background Opacity: ${(widgetOpacity * 100).roundToInt()}%",
                    fontSize = 13.sp
                )
                Slider(
                    value = widgetOpacity,
                    onValueChange = { widgetOpacity = it },
                    valueRange = 0.35f..1.0f,
                    onValueChangeFinished = {
                        onSaveAppearance(widgetOpacity, accentPreset, themeMode)
                    }
                )

                Text("Accent Color", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AccentPreset.entries.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(preset.hex))
                                .border(
                                    width = if (accentPreset == preset) 2.5.dp else 0.dp,
                                    color = Color.White,
                                    shape = CircleShape
                                )
                                .clickable {
                                    accentPreset = preset
                                    onSaveAppearance(widgetOpacity, preset, themeMode)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (accentPreset == preset) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        OutlinedButton(
                            onClick = {
                                themeMode = mode
                                onSaveAppearance(widgetOpacity, accentPreset, mode)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(mode.label, fontWeight = if (themeMode == mode) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
            }

            // 4. Voice Dictation Mode
            SettingsSection(title = "Voice Dictation (STT)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-save immediately", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (voiceAutoSave) "Commits dictated spend immediately with zero delay."
                            else "Shows a 2-second undo/confirm pill before committing.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = voiceAutoSave,
                        onCheckedChange = {
                            voiceAutoSave = it
                            onSaveVoiceAutoSave(it)
                        }
                    )
                }
            }

            // 5. Bank / Google Wallet Notification Listener
            SettingsSection(title = "Bank & Google Wallet Listener") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Monitor payment notifications", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Detects tap-to-pay & card spends locally on-device", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = notifEnabled,
                        onCheckedChange = {
                            notifEnabled = it
                            onSaveNotifications(it, notifAutoDeduct, dupWindowMin, monitoredPackages)
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-deduct immediately", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (notifAutoDeduct) "Deducts automatically without asking."
                            else "Default: posts a confirm notification with Deduct / Ignore buttons.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = notifAutoDeduct,
                        onCheckedChange = {
                            notifAutoDeduct = it
                            onSaveNotifications(notifEnabled, it, dupWindowMin, monitoredPackages)
                        }
                    )
                }

                Text("Cross-app duplicate suppression window: $dupWindowMin min", fontSize = 13.sp)
                Slider(
                    value = dupWindowMin.toFloat(),
                    onValueChange = { dupWindowMin = it.roundToInt() },
                    valueRange = 1f..10f,
                    steps = 8,
                    onValueChangeFinished = {
                        onSaveNotifications(notifEnabled, notifAutoDeduct, dupWindowMin, monitoredPackages)
                    }
                )

                // Android 13+ Restricted Settings Helper Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Android 13+ Sideloaded APK Helper", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            "Android blocks Notification Access for sideloaded APKs until unlocked. Open App Info → tap ⋮ (top right) → Allow restricted settings, then grant Notification Access.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                    context.startActivity(intent)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(" App Info", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Notif Access", fontSize = 12.sp)
                            }
                        }
                    }
                }

                Text("Monitored Finance Apps", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                knownFinanceApps.forEach { appEntry ->
                    val checked = appEntry.packageName in monitoredPackages
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = if (checked) monitoredPackages - appEntry.packageName else monitoredPackages + appEntry.packageName
                                monitoredPackages = next
                                onSaveNotifications(notifEnabled, notifAutoDeduct, dupWindowMin, next)
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                val next = if (isChecked) monitoredPackages + appEntry.packageName else monitoredPackages - appEntry.packageName
                                monitoredPackages = next
                                onSaveNotifications(notifEnabled, notifAutoDeduct, dupWindowMin, next)
                            }
                        )
                        Column {
                            Text(appEntry.displayName, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (appEntry.isInstalled) "Installed · ${appEntry.packageName}" else appEntry.packageName,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Live Test Parser box
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Text("Test Notification Parser", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = parserTestInput,
                    onValueChange = { parserTestInput = it },
                    label = { Text("Paste sample notification text") },
                    modifier = Modifier.fillMaxWidth()
                )
                val parsedPreview = remember(parserTestInput) {
                    BankNotificationParser.parse("", parserTestInput)
                }
                Text(
                    text = if (parsedPreview != null) {
                        val signed = if (parsedPreview.isRefund) parsedPreview.amountCents else -parsedPreview.amountCents
                        "Matched: ${PacingCalculator.formatMoney(signed, currencySymbol, showPlus = true)} · Merchant: ${parsedPreview.merchant}"
                    } else {
                        "No transaction matched in sample text."
                    },
                    fontSize = 12.sp,
                    color = if (parsedPreview != null) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }

            // 6. GitHub Releases Auto-Updater
            SettingsSection(title = "GitHub Auto-Updater") {
                Text(
                    text = "Installed version: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = repoSlug,
                    onValueChange = { repoSlug = it },
                    label = { Text("GitHub Repo (owner/repo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onSaveGitHubRepo(repoSlug) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Save Repo")
                    }
                    Button(
                        onClick = {
                            onSaveGitHubRepo(repoSlug)
                            onCheckForUpdates()
                        },
                        enabled = !isCheckingUpdate,
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(if (isCheckingUpdate) " Checking…" else " Check Updates")
                    }
                }

                when (val u = updateState) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        Text(
                            "Update available: v${u.release.versionName}",
                            color = Color(0xFF22C55E),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        u.release.apkDownloadUrl?.let { url ->
                            Button(
                                onClick = { onDownloadUpdate(url) },
                                enabled = downloadProgress == null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(" Download & Install APK")
                            }
                        }
                    }

                    is UpdateCheckResult.UpToDate -> {
                        Text("You're up to date (v${u.currentVersion}).", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    is UpdateCheckResult.Error -> {
                        Text(u.message, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }

                    null -> Unit
                }

                downloadProgress?.let { progress ->
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 7. Built-In Crash & Error Logs Link
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenErrorLogs),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.BugReport, contentDescription = null)
                        Column {
                            Text("Crash & Error Logs", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(
                                "$errorLogCount recorded entries · Copy or export .txt",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text("View →", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}
