// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Menekan otomatis tombol "Install/Pasang" di dialog konfirmasi sistem, HANYA ketika
 * UpdateManager.awaitingInstallConfirmation sedang true — yaitu hanya pada jendela waktu
 * sesaat setelah app ini SENDIRI memicu instalasi lewat UpdateManager. Cakupan window yang
 * diawasi juga dibatasi lewat accessibility_service_config.xml ke package installer sistem
 * saja, jadi service ini tidak pernah menekan apa pun di layar/app lain.
 */
class UpdateAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!UpdateManager.awaitingInstallConfirmation) return
        val root = rootInActiveWindow ?: return
        if (findAndClickInstallButton(root)) {
            DebugLog.log(this, "UpdateAccessibility", "Tombol konfirmasi instal ditekan otomatis")
            UpdateManager.awaitingInstallConfirmation = false
        }
    }

    private fun findAndClickInstallButton(node: AccessibilityNodeInfo): Boolean {
        val text = node.text?.toString()?.trim()?.lowercase() ?: ""
        val isInstallLabel = text == "install" || text == "pasang" || text == "update" ||
            text == "perbarui" || text == "install anyway" || text == "instal ulang" || text == "ok"
        if (node.isClickable && isInstallLabel) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (findAndClickInstallButton(child)) return true
        }
        return false
    }

    override fun onInterrupt() {}
}
