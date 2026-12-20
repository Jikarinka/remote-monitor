// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * Menerima hasil dari sesi instal PackageInstaller. Kalau statusnya "butuh konfirmasi
 * pengguna" (selalu terjadi untuk app non-sistem), Android mengirim Intent konfirmasi lewat
 * sini yang WAJIB kita teruskan ke startActivity() supaya dialog sistemnya muncul — baru
 * setelah itu UpdateAccessibilityService bisa menekannya otomatis.
 */
class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmIntent = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirmIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(confirmIntent)
                    DebugLog.log(context, "UpdateManager", "Dialog konfirmasi instal sistem ditampilkan")
                } catch (t: Throwable) {
                    DebugLog.logThrowable(context, "UpdateManager", t)
                    UpdateManager.awaitingInstallConfirmation = false
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                DebugLog.log(context, "UpdateManager", "Update TERPASANG SUKSES")
                UpdateManager.awaitingInstallConfirmation = false
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                DebugLog.log(context, "UpdateManager", "Update GAGAL status=$status pesan=$msg")
                UpdateManager.awaitingInstallConfirmation = false
            }
        }
    }
}
