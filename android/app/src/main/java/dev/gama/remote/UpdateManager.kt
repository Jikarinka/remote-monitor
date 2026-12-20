// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Unduh APK baru dari URL (link rilis GitHub) lalu pasang lewat PackageInstaller Session API.
 * Android TETAP menampilkan dialog konfirmasi sistem (tidak ada jalan install benar-benar diam
 * tanpa Device Owner/root) — tapi [UpdateAccessibilityService] menekannya otomatis selama
 * Accessibility Service sudah diaktifkan manual sekali di Settings, dan selama layar HP tidak
 * dalam keadaan terkunci PIN/pola saat update dipicu.
 */
object UpdateManager {
    /** true di antara sesi instal mulai sampai dialog konfirmasi ditekan/timeout. Dibaca oleh
     *  UpdateAccessibilityService supaya ia HANYA menekan tombol saat kita sendiri yang memicu
     *  instalasi ini, bukan di layar lain mana pun. */
    @Volatile var awaitingInstallConfirmation = false

    fun downloadAndInstall(ctx: Context, apkUrl: String) {
        try {
            DebugLog.log(ctx, "UpdateManager", "Mulai unduh update dari $apkUrl")
            val file = download(ctx, apkUrl)
            install(ctx, file)
        } catch (t: Throwable) {
            DebugLog.logThrowable(ctx, "UpdateManager", t)
            awaitingInstallConfirmation = false
        }
    }

    private fun download(ctx: Context, apkUrl: String): File {
        val out = File(ctx.cacheDir, "update.apk")
        val conn = URL(apkUrl).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 15_000
        conn.readTimeout = 120_000
        conn.connect()
        if (conn.responseCode !in 200..299) {
            throw IllegalStateException("Unduh update gagal: HTTP ${conn.responseCode}")
        }
        conn.inputStream.use { input -> out.outputStream().use { output -> input.copyTo(output) } }
        DebugLog.log(ctx, "UpdateManager", "APK update terunduh: ${out.length()} byte")
        return out
    }

    private fun install(ctx: Context, apkFile: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        session.openWrite("update", 0, apkFile.length()).use { out ->
            apkFile.inputStream().use { input -> input.copyTo(out) }
            session.fsync(out)
        }
        val intent = Intent(ctx, UpdateResultReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        else PendingIntent.FLAG_UPDATE_CURRENT
        val pendingIntent = PendingIntent.getBroadcast(ctx, sessionId, intent, flags)
        awaitingInstallConfirmation = true
        DebugLog.log(ctx, "UpdateManager", "Sesi instal dimulai (id=$sessionId), menunggu konfirmasi sistem")
        session.commit(pendingIntent.intentSender)
        session.close()
    }
}
