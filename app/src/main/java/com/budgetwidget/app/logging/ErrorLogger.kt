package com.budgetwidget.app.logging

import android.content.Context
import android.os.Build
import com.budgetwidget.app.BuildConfig
import com.budgetwidget.app.data.BudgetDatabase
import com.budgetwidget.app.data.ErrorLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ErrorLogger {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var appContext: Context
    private lateinit var database: BudgetDatabase
    private var initialized = false

    private val timeFormatter = DateTimeFormatter
        .ofPattern("yyyy-MM-dd HH:mm:ss", Locale.UK)
        .withZone(ZoneId.systemDefault())

    fun init(context: Context, db: BudgetDatabase) {
        if (initialized) return
        appContext = context.applicationContext
        database = db
        initialized = true
        importPendingCrashFiles()
        installUncaughtExceptionHandler()
    }

    private fun installUncaughtExceptionHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val stackTrace = throwableToString(throwable)
                val entity = ErrorLogEntity(
                    timestampMillis = System.currentTimeMillis(),
                    appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    androidSdk = Build.VERSION.SDK_INT,
                    tag = "FATAL_CRASH",
                    threadName = thread.name,
                    message = throwable.message ?: throwable.javaClass.simpleName,
                    stackTrace = stackTrace,
                    isFatal = true
                )
                // Write crash file synchronously first in case Room is interrupted
                writeEmergencyCrashFile(entity)
                runBlocking(Dispatchers.IO) {
                    runCatching {
                        database.errorLogDao().insert(entity)
                        database.errorLogDao().pruneToLatest100()
                    }
                }
            } catch (_: Throwable) {
                // Never mask the original crash
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun log(tag: String, message: String, throwable: Throwable? = null) {
        if (!initialized) return
        val threadName = Thread.currentThread().name
        val stack = throwable?.let { throwableToString(it) } ?: ""
        scope.launch {
            runCatching {
                database.errorLogDao().insert(
                    ErrorLogEntity(
                        timestampMillis = System.currentTimeMillis(),
                        appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        androidSdk = Build.VERSION.SDK_INT,
                        tag = tag,
                        threadName = threadName,
                        message = message,
                        stackTrace = stack,
                        isFatal = false
                    )
                )
                database.errorLogDao().pruneToLatest100()
            }
        }
    }

    fun observeLogs(): Flow<List<ErrorLogEntity>> = database.errorLogDao().observeRecent()

    suspend fun getAllLogs(): List<ErrorLogEntity> = database.errorLogDao().getRecent()

    suspend fun clearAll() {
        database.errorLogDao().clearAll()
        val crashDir = File(appContext.filesDir, "crashes")
        crashDir.listFiles()?.forEach { it.delete() }
    }

    fun formatLogsAsText(logs: List<ErrorLogEntity>): String {
        if (logs.isEmpty()) return "Budget Tracker — No crash or error logs recorded."
        val sb = StringBuilder()
        sb.appendLine("Budget Tracker Diagnostics Log")
        sb.appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("Entries: ${logs.size}")
        sb.appendLine("=".repeat(56))
        logs.forEach { log ->
            val time = timeFormatter.format(Instant.ofEpochMilli(log.timestampMillis))
            val level = if (log.isFatal) "FATAL" else "ERROR"
            sb.appendLine("[$time] [$level] [${log.tag}] (Thread: ${log.threadName})")
            sb.appendLine("App: ${log.appVersion} | Android SDK ${log.androidSdk}")
            sb.appendLine("Message: ${log.message}")
            if (log.stackTrace.isNotBlank()) {
                sb.appendLine(log.stackTrace.trim())
            }
            sb.appendLine("-".repeat(56))
        }
        return sb.toString()
    }

    fun writeExportFile(logs: List<ErrorLogEntity>): File {
        val dir = File(appContext.cacheDir, "logs").apply { mkdirs() }
        val file = File(dir, "budget_tracker_logs_${System.currentTimeMillis()}.txt")
        file.writeText(formatLogsAsText(logs))
        return file
    }

    private fun writeEmergencyCrashFile(entity: ErrorLogEntity) {
        val dir = File(appContext.filesDir, "crashes").apply { mkdirs() }
        val file = File(dir, "crash_${entity.timestampMillis}.txt")
        file.writeText(
            "${entity.timestampMillis}\n${entity.appVersion}\n${entity.androidSdk}\n" +
                "${entity.threadName}\n${entity.message}\n---\n${entity.stackTrace}"
        )
    }

    private fun importPendingCrashFiles() {
        scope.launch {
            val dir = File(appContext.filesDir, "crashes")
            if (!dir.exists()) return@launch
            dir.listFiles()?.forEach { file ->
                runCatching {
                    val text = file.readText()
                    val split = text.split("\n---\n", limit = 2)
                    val headerLines = split[0].lines()
                    if (headerLines.size >= 5) {
                        val ts = headerLines[0].toLongOrNull() ?: file.lastModified()
                        val existing = database.errorLogDao().getRecent()
                        if (existing.none { it.timestampMillis == ts && it.isFatal }) {
                            database.errorLogDao().insert(
                                ErrorLogEntity(
                                    timestampMillis = ts,
                                    appVersion = headerLines[1],
                                    androidSdk = headerLines[2].toIntOrNull() ?: Build.VERSION.SDK_INT,
                                    tag = "FATAL_CRASH",
                                    threadName = headerLines[3],
                                    message = headerLines[4],
                                    stackTrace = split.getOrElse(1) { "" },
                                    isFatal = true
                                )
                            )
                            database.errorLogDao().pruneToLatest100()
                        }
                    }
                    file.delete()
                }
            }
        }
    }

    private fun throwableToString(t: Throwable): String {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        return sw.toString()
    }
}
