package com.astra.schedule

import android.app.Application
import android.util.Log
import java.io.File
import java.util.Date

/**
 * Ловит необработанные исключения и сохраняет стектрейс в filesDir/last_crash.txt,
 * чтобы ошибку можно было показать (меню → «Последняя ошибка»).
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val file = File(filesDir, "last_crash.txt")
                file.writeText(
                    "time=${Date()}\n" +
                        "device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} " +
                        "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n\n" +
                        Log.getStackTraceString(throwable)
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
