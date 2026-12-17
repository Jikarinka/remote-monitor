// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Riwayat notifikasi disimpan ke FILE (bukan cuma disiarkan sekali lewat WebSocket), supaya
 * saat tab Notifikasi di iPhone dibuka, ia bisa MEMINTA riwayatnya lewat HTTP — tidak
 * bergantung sepenuhnya pada WebSocket yang kadang terlewat kalau koneksi sempat putus
 * sebentar (itu sebabnya notifikasi "kadang muncul kadang tidak").
 *
 * File di-reset otomatis setiap 24 jam sejak notifikasi pertama di periode itu, supaya tidak
 * membesar tanpa batas dan supaya riwayat yang ditampilkan tidak basi.
 */
object NotifHistory {
    private const val FILE_NAME = "notif_history.json"
    private const val RESET_INTERVAL_MS = 24L * 60 * 60 * 1000
    private const val MAX_ITEMS = 500

    @Synchronized
    fun append(ctx: Context, pkg: String, title: String?, text: String?, time: Long) {
        val obj = load(ctx)
        val resetAt = obj.optLong("resetAt", 0L)
        var items = obj.optJSONArray("items") ?: JSONArray()
        if (resetAt == 0L || System.currentTimeMillis() - resetAt >= RESET_INTERVAL_MS) {
            items = JSONArray()
            obj.put("resetAt", System.currentTimeMillis())
            DebugLog.log(ctx, "NotifHistory", "Reset riwayat (24 jam berlalu)")
        }
        items.put(
            JSONObject()
                .put("package", pkg)
                .put("title", title ?: "")
                .put("text", text ?: "")
                .put("time", time)
        )
        if (items.length() > MAX_ITEMS) {
            val trimmed = JSONArray()
            for (i in (items.length() - MAX_ITEMS) until items.length()) trimmed.put(items.get(i))
            items = trimmed
        }
        obj.put("items", items)
        save(ctx, obj)
    }

    /** Dipanggil saat iPhone minta GET /notifications/history. */
    @Synchronized
    fun readAllAsJsonArrayString(ctx: Context): String {
        val obj = load(ctx)
        val resetAt = obj.optLong("resetAt", 0L)
        if (resetAt != 0L && System.currentTimeMillis() - resetAt >= RESET_INTERVAL_MS) {
            // Sudah lewat 24 jam sejak reset terakhir tapi belum ada notifikasi baru yang
            // memicu reset otomatis -> anggap kosong juga supaya klien tidak melihat data basi.
            return "[]"
        }
        return (obj.optJSONArray("items") ?: JSONArray()).toString()
    }

    private fun file(ctx: Context) = File(ctx.filesDir, FILE_NAME)

    private fun load(ctx: Context): JSONObject = try {
        val f = file(ctx)
        if (f.exists()) JSONObject(f.readText()) else JSONObject()
    } catch (_: Exception) {
        JSONObject()
    }

    private fun save(ctx: Context, obj: JSONObject) {
        try { file(ctx).writeText(obj.toString()) } catch (_: Exception) {}
    }
}
