// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.net.NetworkInterface
import java.util.Collections

/**
 * Layar kontrol: minta semua izin, tampilkan token & alamat IP (termasuk Tailscale kalau
 * terpasang), dan tombol pintas ke setting yang sering dibutuhkan agar service tidak dibunuh
 * oleh battery manager pabrikan.
 */
class MainActivity : AppCompatActivity() {

    private val permissions = buildList {
        add(android.Manifest.permission.CAMERA)
        add(android.Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ActivityCompat.requestPermissions(this, permissions, 1)

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
            Toast.makeText(this, "Server dimulai", Toast.LENGTH_SHORT).show()
            refresh()
        }
        findViewById<Button>(R.id.btnStop).setOnClickListener {
            stopService(Intent(this, MonitorService::class.java))
            Toast.makeText(this, "Server dihentikan", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnBattery).setOnClickListener { openBatteryOptimizationSettings() }
        findViewById<Button>(R.id.btnNotifAccess).setOnClickListener {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }
        findViewById<Button>(R.id.btnAutostart).setOnClickListener { openAutostartSettings() }
        findViewById<Button>(R.id.btnRegenToken).setOnClickListener {
            Prefs.regenerateToken(this)
            refresh()
        }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    @SuppressLint("SetTextI18n")
    private fun refresh() {
        val token = Prefs.token(this)
        findViewById<TextView>(R.id.tokenText).text =
            "Token: $token\nPort: ${Prefs.PORT}\nAlamat IP perangkat ini:\n${localAddresses()}"
        findViewById<TextView>(R.id.statusText).text =
            "Hubungkan dari app iPhone memakai salah satu alamat di bawah + token ini.\n" +
            "Kalau pakai Tailscale, cari yang berawalan 100."
    }

    private fun localAddresses(): String = try {
        Collections.list(NetworkInterface.getNetworkInterfaces())
            .flatMap { Collections.list(it.inetAddresses) }
            .filter { !it.isLoopbackAddress && it.hostAddress?.contains(":") == false }
            .joinToString("\n") { "  ${it.hostAddress}" }
    } catch (e: Exception) {
        "  (gagal membaca: ${e.message})"
    }

    private fun openBatteryOptimizationSettings() {
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                })
                return
            } catch (_: Exception) {}
        }
        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    /**
     * Pabrikan Android (Xiaomi/MIUI, Oppo/ColorOS, Vivo/FuntouchOS, Samsung) punya battery
     * manager sendiri di luar Android standar yang sering mematikan service latar belakang.
     * Ini mencoba membuka layar autostart/pengelola baterai masing-masing; kalau activity-nya
     * tidak ada di ROM pengguna, jatuh ke halaman App Info biasa.
     */
    private fun openAutostartSettings() {
        val candidates = listOf(
            Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent().setClassName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            Intent().setClassName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            Intent().setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            Intent().setClassName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
            Intent().setClassName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
        )
        for (i in candidates) {
            try {
                startActivity(i)
                return
            } catch (_: Exception) {}
        }
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        Toast.makeText(this, "ROM ini tidak dikenali; dibuka halaman App Info — cari \"Autostart\" atau \"Battery\" di sana", Toast.LENGTH_LONG).show()
    }
}
