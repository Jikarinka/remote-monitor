// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Menangkap notifikasi masuk (termasuk WhatsApp) dan menyiarkannya lewat EventBus ke
 * semua klien WebSocket yang terhubung. Perlu diaktifkan manual sekali oleh pengguna di
 * Settings > Apps > Special access > Notification access (tidak bisa diminta seperti izin biasa).
 */
class NotifListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString()
        val text = extras.getCharSequence("android.text")?.toString()
        EventBus.notification(sbn.packageName, title, text, sbn.postTime)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Tidak diteruskan untuk v1; bisa ditambah kalau perlu status "dihapus".
    }
}
