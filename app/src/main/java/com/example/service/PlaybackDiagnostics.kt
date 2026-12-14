package com.example.service

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Служебный журнал воспроизведения, который переживает и саму поломку, и момент выгрузки.
 *
 * Logcat живёт недолго: во время воспроизведения процесс забивается логами MediaCodec, и
 * нужные строки вытесняются из буфера, а журнал системы о причинах остановки сервиса
 * пишется вообще от system uid и в выгрузку процесса не попадает. Поэтому ключевые
 * события пишутся ещё и в файл - его можно выгрузить в любой момент, уже после того
 * как музыка остановилась.
 */
object PlaybackDiagnostics {

    /**
     * Идентификатор сборки: по нему видно, какая версия приложения дала журнал.
     * Заполняется в [init] из PackageManager; до инициализации - "unknown".
     */
    @Volatile
    var BUILD_ID: String = "unknown"
        private set

    private const val TAG = "TempPlayer"
    private const val FILE_NAME = "playback_diag.txt"
    private const val MAX_BYTES = 256 * 1024

    @Volatile
    private var target: File? = null

    /**
     * Single background writer: [log] is called from the main thread (position tracking,
     * service lifecycle), and appending/trimming the file must never block the caller.
     * The bounded queue keeps a stuck disk from growing memory without limit.
     */
    private val writerThreadNumber = AtomicInteger()
    private val writer = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(256),
        ThreadFactory { task ->
            Thread(task, "PlaybackDiagnostics-" + writerThreadNumber.incrementAndGet()).apply { isDaemon = true }
        },
        ThreadPoolExecutor.DiscardOldestPolicy()
    )

    fun init(context: Context) {
        val appContext = context.applicationContext
        synchronized(this) {
            if (target == null) {
                val logsDir = File(appContext.filesDir, "logs").apply { mkdirs() }
                val migrated = File(logsDir, FILE_NAME)
                // Logs written by older versions directly into filesDir are migrated on first access.
                val legacy = File(appContext.filesDir, FILE_NAME)
                if (!migrated.exists() && legacy.exists()) {
                    try {
                        legacy.renameTo(migrated)
                    } catch (_: Exception) {
                    }
                }
                target = migrated
                BUILD_ID = readVersion(appContext)
            }
        }
        log("build=$BUILD_ID")
    }

    private fun readVersion(context: Context): String {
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
            "${packageInfo.versionName} (${versionCode})"
        } catch (_: Exception) {
            "unknown"
        }
    }

    fun log(message: String) {
        val file = target ?: return
        try {
            writer.execute {
                try {
                    synchronized(this) {
                        file.appendText("${System.currentTimeMillis()} $message\n")
                        if (file.length() > MAX_BYTES) {
                            val bytes = file.readBytes()
                            val from = (bytes.size - MAX_BYTES / 2).coerceAtLeast(0)
                            file.writeBytes(bytes.copyOfRange(from, bytes.size))
                        }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Не удалось записать журнал воспроизведения: ${t.message}")
                }
            }
        } catch (_: Exception) {
            // A saturated diagnostic queue must never affect playback.
        }
    }

    fun read(): String {
        val file = target ?: return "Журнал воспроизведения недоступен: файл не инициализирован"
        return try {
            synchronized(this) {
                if (file.exists()) file.readText() else "Журнал воспроизведения пуст"
            }
        } catch (t: Throwable) {
            "Не удалось прочитать журнал воспроизведения: ${t.message}"
        }
    }
}
