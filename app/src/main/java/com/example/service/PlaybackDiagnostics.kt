package com.example.service

import android.content.Context
import android.util.Log
import java.io.File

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

    /** Идентификатор сборки: по нему видно, какая версия приложения дала журнал. */
    const val BUILD_ID = "koda2-notification-diag-2026-12-02"

    private const val TAG = "TempPlayer"
    private const val FILE_NAME = "playback_diag.txt"
    private const val MAX_BYTES = 256 * 1024

    @Volatile
    private var target: File? = null

    fun init(context: Context) {
        val appContext = context.applicationContext
        synchronized(this) {
            if (target == null) {
                target = File(appContext.filesDir, FILE_NAME)
            }
        }
        log("build=$BUILD_ID")
    }

    fun log(message: String) {
        val file = target ?: return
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
