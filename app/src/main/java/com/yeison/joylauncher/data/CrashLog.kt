package com.yeison.joylauncher.data

import android.content.Context
import java.io.File

/**
 * Si la app se cierra por un error, guarda qué pasó para mostrarlo al volver a abrir
 * (así se puede arreglar sin tener que conectar cables).
 */
object CrashLog {
    private fun file(c: Context) = File(c.filesDir, "ultimo_error.txt")

    fun install(c: Context) {
        val app = c.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { file(app).writeText(describe(e)) }
            runCatching { Features.crashed(app, com.yeison.joylauncher.BuildConfig.VERSION_CODE) }
            prev?.uncaughtException(t, e)
        }
    }

    fun describe(e: Throwable): String {
        val sb = StringBuilder()
        sb.append(e.javaClass.simpleName).append(": ").append(e.message ?: "").append('\n')
        e.stackTrace.take(12).forEach { sb.append("  en ").append(it.className.substringAfterLast('.')).append('.').append(it.methodName).append(':').append(it.lineNumber).append('\n') }
        e.cause?.let { sb.append("Causa: ").append(it.javaClass.simpleName).append(": ").append(it.message ?: "").append('\n') }
        return sb.toString()
    }

    /** Devuelve el último error guardado (y lo borra). */
    fun takeLast(c: Context): String? {
        val f = file(c)
        if (!f.exists()) return null
        val t = runCatching { f.readText() }.getOrNull()
        f.delete()
        return t
    }
}
