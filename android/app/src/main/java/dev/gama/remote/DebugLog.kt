// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log sederhana ke file di penyimpanan app sendiri. Tidak butuh USB debugging/adb/root —
 * bisa dibaca dan disalin langsung dari dalam app (tombol "Lihat & salin log" di MainActivity).
 * Dipakai juga oleh UncaughtHandler untuk mencatat alasan crash terakhir sebelum app ditutup
 * paksa oleh Android, supaya penyebabnya bisa diketahui di sesi berikutnya.
 */
object DebugLog {
    private const val MAX_BYTES = 200_000
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private fun file(ctx: Context) = File(ctx.filesDir, "debug.log")

    @Synchronized
    fun log(ctx: Context, tag: String, msg: String) {
        try {
            val line = "${fmt.format(Date())} [$tag] $msg\n"
            val f = file(ctx)
            f.appendText(line)
            if (f.length() > MAX_BYTES) {
                val text = f.readText()
                f.writeText(text.takeLast(MAX_BYTES / 2))
            }
        } catch (_: Exception) {
            // logging tidak boleh sampai menyebabkan crash baru
        }
    }

    fun logThrowable(ctx: Context, tag: String, t: Throwable) {
        log(ctx, tag, "EXCEPTION: ${t.javaClass.simpleName}: ${t.message}\n" + t.stackTraceToString().take(4000))
    }

    fun read(ctx: Context): String = try {
        file(ctx).takeIf { it.exists() }?.readText() ?: "(belum ada log)"
    } catch (e: Exception) {
        "(gagal baca log: ${e.message})"
    }

    fun clear(ctx: Context) {
        try { file(ctx).writeText("") } catch (_: Exception) {}
    }

    /** Dipasang sekali di Application.onCreate(): mencatat crash apa pun sebelum Android menutup paksa app. */
    fun installCrashHandler(ctx: Context) {
        val appCtx = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                log(appCtx, "CRASH", "Thread '${thread.name}' crash tak tertangani:")
                logThrowable(appCtx, "CRASH", throwable)
            } catch (_: Exception) {}
            previous?.uncaughtException(thread, throwable)
        }
    }
}
