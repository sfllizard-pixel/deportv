package com.deportv.app

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Si la app se cierra por un error, lo guarda; al volver a abrirla se enseña en pantalla
 * para poder hacerle una foto y arreglarlo.
 */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val head = "DeporTV ${BuildConfig.VERSION_NAME} · " +
                    SimpleDateFormat("dd/MM HH:mm", Locale("es", "ES")).format(Date()) + " · hilo ${thread.name}\n"
                file(app).writeText(head + sw.toString().lineSequence().take(40).joinToString("\n"))
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, e)
        }
    }

    fun take(ctx: Context): String? {
        val f = file(ctx)
        if (!f.exists()) return null
        return try { f.readText() } catch (_: Exception) { null } finally { f.delete() }
    }
}
