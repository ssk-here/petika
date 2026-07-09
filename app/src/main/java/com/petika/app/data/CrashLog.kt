package com.petika.app.data

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/**
 * The app has no internet, so there is no crash reporting. Instead a global
 * uncaught-exception handler writes the last crash to app-private `crash.log`,
 * viewable and clearable from About (P3-2) — the only debugging channel there is.
 */
object CrashLog {

    private const val FILE = "crash.log"

    private fun file(context: Context) = File(context.filesDir, FILE)

    fun record(context: Context, thread: Thread, throwable: Throwable) {
        runCatching {
            val stack = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }
            file(context).writeText(
                "Petika crash\n" +
                    "when: ${Date()}\n" +
                    "thread: ${thread.name}\n\n" +
                    stack.toString()
            )
        }
    }

    fun read(context: Context): String? =
        file(context).takeIf { it.exists() }?.runCatching { readText() }?.getOrNull()?.ifBlank { null }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
