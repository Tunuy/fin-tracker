package ua.fin.tracker

import android.app.Application
import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Записує причину вильоту у файл, щоб показати її на екрані при наступному запуску. */
object CrashLog {
    private fun file(ctx: Context): File = File(ctx.filesDir, "crash.txt")

    fun trace(e: Throwable): String {
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        return sw.toString()
    }

    fun save(ctx: Context, text: String) {
        try {
            file(ctx).writeText(text.take(6000))
        } catch (x: Throwable) {
            // нічого не робимо: запис журналу не повинен ламати застосунок
        }
    }

    fun read(ctx: Context): String? {
        return try {
            val f = file(ctx)
            if (f.exists()) f.readText() else null
        } catch (x: Throwable) {
            null
        }
    }

    fun clear(ctx: Context) {
        try {
            file(ctx).delete()
        } catch (x: Throwable) {
            // ігноруємо
        }
    }
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            CrashLog.save(applicationContext, "Потік: " + thread.name + "\n" + CrashLog.trace(error))
            old?.uncaughtException(thread, error)
        }
    }
}
