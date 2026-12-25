// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.net.NetworkInterface
import java.util.Collections

/**
 * Layar kontrol + dasbor diagnostik: status izin apa adanya (bukan asumsi), dan tombol untuk
 * melihat/menyalin log app sendiri (debug.log) tanpa perlu adb/root, supaya kalau ada yang
 * tidak jalan (kamera/notifikasi/lokasi) penyebabnya bisa dibaca langsung dari HP.
 */
class MainActivity : AppCompatActivity() {

    private val permissions = buildList {
        add(android.Manifest.permission.CAMERA)
        add(android.Manifest.permission.RECORD_AUDIO)
        add(android.Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ActivityCompat.requestPermissions(this, permissions, 1)

        // Isi field username/password sekali saja di sini (bukan di refresh(), yang juga
        // dipanggil tiap onResume) supaya ketikan user tidak tertimpa ulang saat layar
        // disegarkan sementara dia belum menekan Simpan.
        findViewById<EditText>(R.id.editUsername).setText(Prefs.username(this))
        findViewById<EditText>(R.id.editPassword).setText(Prefs.password(this))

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
        findViewById<Button>(R.id.btnInstallPermission).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
        }
        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "Cari \"Remote Monitor auto-update\" di daftar, lalu aktifkan", Toast.LENGTH_LONG).show()
        }
        findViewById<Button>(R.id.btnLocationBg).setOnClickListener { requestBackgroundLocation() }
        findViewById<Button>(R.id.btnSaveCredentials).setOnClickListener {
            val user = findViewById<EditText>(R.id.editUsername).text.toString().trim()
            val pass = findViewById<EditText>(R.id.editPassword).text.toString()
            if (user.isEmpty() || pass.isEmpty()) {
                Toast.makeText(this, "Username dan password tidak boleh kosong", Toast.LENGTH_SHORT).show()
            } else {
                Prefs.setUsername(this, user)
                Prefs.setPassword(this, pass)
                Toast.makeText(this, "Tersimpan. Hentikan lalu Mulai lagi server supaya dipakai.", Toast.LENGTH_LONG).show()
                refresh()
            }
        }
        findViewById<Button>(R.id.btnRegenPassword).setOnClickListener {
            Prefs.regeneratePassword(this)
            Toast.makeText(this, "Password baru dibuat. Hentikan lalu Mulai lagi server supaya dipakai.", Toast.LENGTH_LONG).show()
            refresh()
        }
        findViewById<Button>(R.id.btnCopyLog).setOnClickListener {
            val log = DebugLog.read(this)
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("log", log))
            Toast.makeText(this, "Log disalin ke clipboard", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnClearLog).setOnClickListener {
            DebugLog.clear(this)
            refresh()
        }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, perms, results)
        DebugLog.log(this, "MainActivity", "Hasil izin: " + perms.zip(results.toTypedArray())
            .joinToString { (p, r) -> "$p=${if (r == 0) "granted" else "denied"}" })
        refresh()
    }

    private fun requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ActivityCompat.requestPermissions(
                this, arrayOf(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION), 2
            )
        } else {
            Toast.makeText(this, "Tidak perlu di versi Android ini", Toast.LENGTH_SHORT).show()
        }
    }

    @SuppressLint("SetTextI18n")
    private fun refresh() {
        findViewById<TextView>(R.id.serverInfoText).text =
            "Port: ${Prefs.PORT}\nAlamat IP perangkat ini:\n${localAddresses()}"
        findViewById<TextView>(R.id.statusText).text =
            "Hubungkan dari app iPhone memakai salah satu alamat di bawah + username/password " +
            "yang Anda atur di bawah.\nKalau pakai Tailscale, cari yang berawalan 100."

        findViewById<TextView>(R.id.diagText).text = buildDiagnosticText()
    }

    private fun buildDiagnosticText(): String {
        val sb = StringBuilder()
        sb.appendLine("=== STATUS NYATA (dicek sekarang) ===")
        sb.appendLine(permLine("Kamera", android.Manifest.permission.CAMERA))
        sb.appendLine(permLine("Mikrofon (audio video)", android.Manifest.permission.RECORD_AUDIO))
        sb.appendLine(permLine("Lokasi (saat dipakai)", android.Manifest.permission.ACCESS_FINE_LOCATION))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            sb.appendLine(permLine("Lokasi latar belakang", android.Manifest.permission.ACCESS_BACKGROUND_LOCATION))
        }
        val pm = getSystemService(PowerManager::class.java)
        sb.appendLine("Battery optimization diabaikan: ${pm.isIgnoringBatteryOptimizations(packageName)}")
        val notifOn = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        sb.appendLine("Akses notifikasi aktif: $notifOn")
        sb.appendLine("Accessibility auto-update aktif: ${isAccessibilityServiceEnabled()}")
        sb.appendLine("Bisa pasang app dari sumber ini: ${packageManager.canRequestPackageInstalls()}")
        sb.appendLine("Service pemantauan sedang berjalan: ${isServiceRunning()}")
        sb.appendLine()
        sb.appendLine("=== LOG TERAKHIR ===")
        sb.append(DebugLog.read(this).takeLast(2500))
        return sb.toString()
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = "$packageName/${UpdateAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    private fun permLine(label: String, perm: String): String {
        val granted = ActivityCompat.checkSelfPermission(this, perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
        return "$label: $granted"
    }

    @Suppress("DEPRECATION")
    private fun isServiceRunning(): Boolean {
        val am = getSystemService(ActivityManager::class.java) ?: return false
        return am.getRunningServices(50).any { it.service.className == MonitorService::class.java.name }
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
