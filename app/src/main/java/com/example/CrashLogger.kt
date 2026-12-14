package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.BufferedReader
import java.io.File
import java.io.FileWriter
import java.io.InputStreamReader
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.io.StringWriter
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object CrashLogger {

    private const val TAG = "CrashLogger"
    private const val CRASH_LOG_FILE_NAME = "crash.log"
    private const val FULL_EXPORT_LOG_FILE_NAME = "app_logs.txt"
    private const val LOGCAT_TIMEOUT_MS = 20_000L
    private const val MAX_LOGCAT_LINES = 8000

    /** The crash log is appended on every crash; cap it so it cannot grow without bound. */
    private const val MAX_CRASH_LOG_BYTES = 256 * 1024L

    private var defaultHandler: Thread.UncaughtExceptionHandler? = null
    private var isInitialized = false

    /**
     * Background scope for log export (logcat dump, report writing) so the UI thread is never
     * blocked — a hanging `logcat` process used to cause ANR.
     */
    private val exportScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /**
     * Инициализирует обработчик необработанных исключений.
     * Должен вызываться как можно раньше, например в Application.onCreate.
     */
    fun init(context: Context) {
        if (isInitialized) return
        isInitialized = true

        val appContext = context.applicationContext
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                saveCrashLog(appContext, thread, throwable)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save crash log", e)
            } finally {
                // Передаем управление стандартному системному обработчику
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    /**
     * Записывает детальный отчёт об ошибке в файл crash.log во внутреннем хранилище.
     */
    private fun saveCrashLog(context: Context, thread: Thread, throwable: Throwable) {
        val timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now())
        val appVersion = getAppVersion(context)
        val threadName = thread.name

        val stringWriter = StringWriter()
        val printWriter = PrintWriter(stringWriter)
        throwable.printStackTrace(printWriter)
        val stackTrace = stringWriter.toString()

        val logEntry = buildString {
            appendLine("==================== CRASH REPORT ====================")
            appendLine("Timestamp: $timestamp")
            appendLine("App Version: $appVersion")
            appendLine("Package: ${context.packageName}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $threadName (ID: ${thread.id})")
            appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message}")
            appendLine("Stack trace:")
            appendLine(stackTrace)
            appendLine("======================================================")
            appendLine()
        }

        val logFile = getCrashLogFile(context)
        trimCrashLogIfNeeded(logFile)
        FileWriter(logFile, true).use { writer ->
            writer.write(logEntry)
            writer.flush()
        }
        Log.e(TAG, "Crash report recorded into ${logFile.absolutePath}")
    }

    /**
     * Keeps only the tail of an oversized crash log. Reads at most the kept tail instead of
     * the whole file, so a log that already grew large cannot OOM the crashing thread (or a
     * later export, which reads the whole file) while it is being trimmed.
     */
    private fun trimCrashLogIfNeeded(logFile: File) {
        try {
            if (logFile.length() <= MAX_CRASH_LOG_BYTES) return
            val keepBytes = (MAX_CRASH_LOG_BYTES / 2).toInt()
            val tail = ByteArray(keepBytes)
            RandomAccessFile(logFile, "r").use { raf ->
                raf.seek((logFile.length() - keepBytes).coerceAtLeast(0L))
                raf.readFully(tail)
            }
            logFile.writeBytes(tail)
        } catch (_: Exception) {
            // Trimming must never mask the crash being recorded.
        }
    }

    /**
     * Получает версию приложения из PackageInfo с учётом версий Android.
     */
    fun getAppVersion(context: Context): String {
        return try {
            val pm = context.packageManager
            val packageInfo: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }

            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }

            "${packageInfo.versionName} ($versionCode)"
        } catch (e: Exception) {
            "Unknown"
        }
    }

    /**
     * Directory with diagnostic logs. It is the only tree exposed through FileProvider
     * (see res/xml/file_paths.xml), so log files must live here and nowhere else.
     * Logs written by older versions directly into filesDir are migrated on first access.
     */
    private fun getLogDir(context: Context): File {
        val dir = File(context.filesDir, "logs")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun logFileInLogDir(context: Context, name: String): File {
        val target = File(getLogDir(context), name)
        val legacy = File(context.filesDir, name)
        if (!target.exists() && legacy.exists()) {
            try {
                legacy.renameTo(target)
            } catch (_: Exception) {
                // Migration is best-effort: a fresh log file is created on the next write.
            }
        }
        return target
    }

    /**
     * Возвращает дескриптор файла crash.log во внутреннем хранилище приложения.
     */
    fun getCrashLogFile(context: Context): File {
        return logFileInLogDir(context, CRASH_LOG_FILE_NAME)
    }

    /**
     * Возвращает дескриптор файла app_logs.txt для экспорта диагностического отчёта.
     */
    fun getExportLogFile(context: Context): File {
        return logFileInLogDir(context, FULL_EXPORT_LOG_FILE_NAME)
    }

    /**
     * Проверяет, существует ли файл лога крашей и не пустой ли он.
     */
    fun hasCrashLog(context: Context): Boolean {
        val file = getCrashLogFile(context)
        return file.exists() && file.length() > 0L
    }

    /**
     * Читает содержимое лога крашей.
     */
    fun readCrashLog(context: Context): String? {
        val file = getCrashLogFile(context)
        return if (file.exists() && file.length() > 0L) {
            file.readText()
        } else {
            null
        }
    }

    /**
     * Очищает файл лога крашей.
     */
    fun clearCrashLog(context: Context): Boolean {
        val file = getCrashLogFile(context)
        return if (file.exists()) file.delete() else true
    }

    /**
     * Считывает дамп logcat и оставляет только те строки, которые принимает фильтр.
     *
     * Чтение идёт в отдельном потоке, а процесс убивается по таймауту: зависание logcat
     * без него вызывало ANR.
     */
    private fun dumpLogcat(args: Array<String>, filter: (String) -> Boolean): String {
        var process: Process? = null
        var readerThread: Thread? = null
        val log = StringBuilder()
        val readFailure = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)

        return try {
            val runningProcess = Runtime.getRuntime().exec(args)
            process = runningProcess
            runningProcess.errorStream.close()
            readerThread = Thread({
                try {
                    BufferedReader(InputStreamReader(runningProcess.inputStream)).use { reader ->
                        var count = 0
                        // Во время воспроизведения процесс забивается логами MediaCodec,
                        // поэтому короткое окно вытесняло нужные строки из выгрузки.
                        while (count < MAX_LOGCAT_LINES) {
                            val line = reader.readLine() ?: break
                            if (filter(line)) {
                                synchronized(log) { log.appendLine(line) }
                            }
                            count++
                        }
                    }
                } catch (error: Throwable) {
                    readFailure.set(error)
                }
            }, "CrashLogger-logcat-reader").apply {
                isDaemon = true
                start()
            }

            if (!runningProcess.waitFor(LOGCAT_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                runningProcess.destroyForcibly()
                runningProcess.inputStream.close()
                readerThread.join(500)
                return "Logcat не ответил в течение $LOGCAT_TIMEOUT_MS мс — процесс был прерван"
            }
            readerThread.join(500)
            synchronized(log) {
                if (log.isNotEmpty()) log.toString()
                else readFailure.get()?.let { "Не удалось прочитать logcat: ${it.message}" }
                    ?: "Logcat пуст или недоступен"
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            "Logcat был прерван: ${e.message}"
        } catch (e: Exception) {
            "Не удалось получить logcat: ${e.message}"
        } finally {
            try { process?.inputStream?.close() } catch (_: Exception) {}
            try { process?.errorStream?.close() } catch (_: Exception) {}
            try { process?.outputStream?.close() } catch (_: Exception) {}
            if (process?.isAlive == true) process.destroyForcibly()
            if (readerThread?.isAlive == true) readerThread.interrupt()
        }
    }

    /**
     * Считывает последние строки из logcat для текущего процесса.
     * Имеет таймаут: зависание logcat без него вызывало ANR.
     */
    private fun getRecentLogcat(): String {
        val pid = android.os.Process.myPid()
        return dumpLogcat(arrayOf("logcat", "-d", "-v", "time", "--pid=$pid")) { true }
    }

    /**
     * Системные логи, которые объясняют, почему был остановлен сервис воспроизведения.
     *
     * Логи самого процесса приложения их не содержат: система пишет причину остановки
     * сервиса (kill, заморозка приложения, отказ в foreground) от себя, от system uid.
     */
    private fun getRecentSystemLogcat(): String {
        val keywords = listOf(
            "PlaybackService",
            "MediaSession",
            "MediaController",
            "MediaNotification",
            "SessionService",
            "mediaPlayback",
            "ForegroundService",
            "foreground service",
            "startForeground",
            "ForegroundServiceStartNotAllowed",
            "background service",
            "ServiceRecord",
            "ActiveServices",
            "ActivityManager",
            "ActivityTaskManager",
            "NotificationService",
            "NotificationManager",
            "PowerManager",
            "Killing",
            "ANR in",
            "AndroidRuntime",
            "app_freeze",
            "Frozen",
            "SmartPower"
        )
        return dumpLogcat(arrayOf("logcat", "-d", "-v", "time", "-t", "4000")) { line ->
            keywords.any { line.contains(it, ignoreCase = true) }
        }
    }

    /**
     * Generates the full diagnostic report file. Called from the background in [exportLogs].
     */
    private fun generateFullLogReport(context: Context): File {
        val exportFile = getExportLogFile(context)
        val timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now())
        val crashLog = readCrashLog(context)
        val logcatLogs = getRecentLogcat()
        val systemLogs = getRecentSystemLogcat()
        val playbackDiag = com.example.service.PlaybackDiagnostics.read()

        val reportContent = buildString {
            appendLine("=================================================================")
            appendLine("           ОТЧЁТ ДИАГНОСТИКИ ПРИЛОЖЕНИЯ (APP LOGS)")
            appendLine("=================================================================")
            appendLine("Дата создания: $timestamp")
            appendLine("Приложение: ${context.packageName}")
            appendLine("Версия: ${getAppVersion(context)}")
            appendLine("Устройство: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.PRODUCT})")
            appendLine("Android OS: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Архитектура: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        appendLine("Сборка: ${com.example.service.PlaybackDiagnostics.BUILD_ID}")
            appendLine("Память процесса (heap): ${Runtime.getRuntime().totalMemory() / (1024 * 1024)} MB / ${Runtime.getRuntime().maxMemory() / (1024 * 1024)} MB")
            appendLine("=================================================================")
            appendLine()
            appendLine("----------------- 1. ИСТОРИЯ КРАШЕЙ (CRASH LOG) -----------------")
            if (crashLog != null && crashLog.isNotBlank()) {
                appendLine(crashLog)
            } else {
                appendLine("Необработанных критических падений не зафиксировано.")
            }
            appendLine("-----------------------------------------------------------------")
            appendLine()
            appendLine("----------------- 2. СИСТЕМНЫЕ ЛОГИ (LOGCAT) --------------------")
            appendLine(logcatLogs)
            appendLine("-----------------------------------------------------------------")
            appendLine()
            appendLine("---------- 3. ЛОГИ СИСТЕМЫ ПО СЕРВИСУ ВОСПРОИЗВЕДЕНИЯ ------------")
            appendLine(systemLogs)
            appendLine("-----------------------------------------------------------------")
            appendLine()
            appendLine("------- 4. ЖУРНАЛ ВОСПРОИЗВЕДЕНИЯ (ПЕРЕЖИВАЕТ ПОЛОМКУ) ---------------")
            appendLine(playbackDiag)
            appendLine("-----------------------------------------------------------------")
            appendLine("КОНЕЦ ОТЧЁТА")
        }

        exportFile.writeText(reportContent)
        return exportFile
    }

    /**
     * Выгружает файл логов (.txt) через стандартный системный диалог Android (ACTION_SEND).
     * Выполняется в фоновом потоке: logcat-процесс и запись файла не блокируют UI.
     */
    fun exportLogs(context: Context) {
        exportScope.launch(Dispatchers.IO) {
            try {
                val logFile = generateFullLogReport(context)
                // Switch back to main thread for the UI call (startActivity)
                withContext(Dispatchers.Main) {
                    val authority = "${context.packageName}.fileprovider"
                    val contentUri = FileProvider.getUriForFile(context, authority, logFile)

                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        putExtra(Intent.EXTRA_SUBJECT, "Логи приложения ${context.packageName} - app_logs.txt")
                        putExtra(Intent.EXTRA_TEXT, "Диагностический файл логов приложения во вложении (app_logs.txt).")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }

                    val chooser = Intent.createChooser(sendIntent, "Выгрузить логи приложения").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }

                    context.startActivity(chooser)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e(TAG, "Ошибка выгрузки логов", e)
                    Toast.makeText(context, "Не удалось выгрузить логи: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /**
     * Отправляет файл crash.log через системный диалог выбора приложения (ACTION_SEND)
     * с использованием FileProvider.
     */
    fun shareCrashLog(context: Context) {
        exportScope.launch(Dispatchers.IO) {
            try {
                val crashFile = getCrashLogFile(context)
                if (!crashFile.exists() || crashFile.length() == 0L) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Файл crash.log пока пуст", Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    val authority = "${context.packageName}.fileprovider"
                    val contentUri = FileProvider.getUriForFile(context, authority, crashFile)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        putExtra(Intent.EXTRA_SUBJECT, "Лог ошибок приложения ${context.packageName} - crash.log")
                        putExtra(Intent.EXTRA_TEXT, "Файл с зарегистрированными сбоями приложения (crash.log).")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(sendIntent, "Отправить лог ошибок").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Log.e(TAG, "Ошибка отправки crash.log", e)
                    Toast.makeText(context, "Не удалось отправить crash.log: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

/**
 * Удобная функция верхнего уровня для отправки/выгрузки логов из любого места.
 */
fun shareCrashLog(context: Context) {
    CrashLogger.shareCrashLog(context)
}
