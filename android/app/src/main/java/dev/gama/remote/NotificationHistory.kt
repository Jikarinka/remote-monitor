// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Riwayat notifikasi disimpan ke file di penyimpanan app sendiri, supaya tidak hilang kalau
 * WebSocket sempat putus saat notifikasi masuk (live push lewat EventBus tidak menjamin sampai
 * kalau iPhone sedang tidak terhubung). iPhone mengambil riwayat ini lewat HTTP setiap kali tab
 * Notifikasi dibuka, jadi selalu lihat daftar lengkap, bukan cuma yang kebetulan live.
 */
object NotificationHistory {
    private const val MAX_ENTRIES = 300
    private fun file(ctx: Context) = File(ctx.filesDir, "notif_history.json")

    @Synchronized
    fun add(ctx: Context, pkg: String, title: String?, text: String?, time: Long) {
        try {
            val arr = readAllLocked(ctx)
            arr.put(
                JSONObject()
                    .put("package", pkg)
                    .put("title", title ?: "")
                    .put("text", text ?: "")
                    .put("time", time)
            )
            val trimmed = JSONArray()
            val start = maxOf(0, arr.length() - MAX_ENTRIES)
            for (i in start until arr.length()) trimmed.put(arr.get(i))
            file(ctx).writeText(trimmed.toString())
        } catch (e: Exception) {
            DebugLog.logThrowable(ctx, "NotificationHistory", e)
        }
    }

    @Synchronized
    fun readJson(ctx: Context): String = try {
        readAllLocked(ctx).toString()
    } catch (e: Exception) {
        "[]"
    }

    private fun readAllLocked(ctx: Context): JSONArray {
        val f = file(ctx)
        if (!f.exists()) return JSONArray()
        return try {
            JSONArray(f.readText())
        } catch (e: Exception) {
            JSONArray()
        }
    }
}
