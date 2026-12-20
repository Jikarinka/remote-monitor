// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Riwayat notifikasi disimpan ke FILE (bukan cuma disiarkan sekali lewat WebSocket), supaya
 * saat tab Notifikasi di iPhone dibuka, ia bisa MEMINTA SEMUA riwayat hari ini lewat HTTP —
 * tidak bergantung sepenuhnya pada WebSocket yang kadang terlewat kalau koneksi sempat putus
 * sebentar.
 *
 * Riwayat mengikuti HARI KALENDER di HP Android (00:00–23:59 waktu lokal HP), bukan 24 jam
 * bergulir sejak notifikasi pertama — begitu tanggal berganti, riwayat hari sebelumnya otomatis
 * tidak ikut terbawa ke hari baru.
 *
 * PENTING buat yang sedang nge-tes: meng-uninstall lalu install ulang app ini MENGHAPUS file
 * ini juga (itu perilaku standar Android saat uninstall, bukan bug) — jadi kalau baru saja
 * install ulang, riwayat memang akan kosong/baru 1 lagi, bukan berarti penyimpanannya rusak.
 */
object NotifHistory {
    private const val FILE_NAME = "notif_history.json"
    private const val MAX_ITEMS = 1000
    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        timeZone = TimeZone.getDefault()
    }

    private fun todayKey(): String = dayFormat.format(Date())

    @Synchronized
    fun append(ctx: Context, pkg: String, title: String?, text: String?, time: Long) {
        val obj = load(ctx)
        val storedDay = obj.optString("day", "")
        var items = obj.optJSONArray("items") ?: JSONArray()
        val today = todayKey()
        if (storedDay != today) {
            items = JSONArray()
            obj.put("day", today)
            if (storedDay.isNotEmpty()) {
                DebugLog.log(ctx, "NotifHistory", "Hari berganti ($storedDay -> $today), riwayat direset")
            }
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
        DebugLog.log(ctx, "NotifHistory", "Tersimpan: ${items.length()} notifikasi untuk hari $today")
    }

    /** Dipanggil saat iPhone minta GET /notifications/history. Mengembalikan semua notifikasi HARI INI. */
    @Synchronized
    fun readAllAsJsonArrayString(ctx: Context): String {
        val obj = load(ctx)
        if (obj.optString("day", "") != todayKey()) {
            DebugLog.log(ctx, "NotifHistory", "Diminta iPhone: 0 (hari berbeda atau belum ada data)")
            return "[]"
        }
        val items = obj.optJSONArray("items") ?: JSONArray()
        DebugLog.log(ctx, "NotifHistory", "Diminta iPhone: ${items.length()} notifikasi dikirim")
        return items.toString()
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
