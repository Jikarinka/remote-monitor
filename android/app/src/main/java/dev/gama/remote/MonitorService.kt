// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.google.android.gms.location.*
import org.json.JSONObject

/**
 * Service latar belakang yang tidak pernah tidur selama diizinkan OS: menjalankan server HTTP
 * lokal (kamera on-demand + lokasi + event), memperbarui lokasi berkala, dan tetap hidup lewat
 * notifikasi foreground (wajib dari Android 8+) serta BootReceiver (hidup lagi setelah restart).
 */
class MonitorService : LifecycleService() {

    private var server: HttpServer? = null
    private var camera: CameraFrameProvider? = null
    private var liveCamera: LiveCameraSession? = null
    private lateinit var fused: FusedLocationProviderClient
    private var lastLocationJson: String? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            DebugLog.log(this@MonitorService, "Location", "update: ${loc.latitude}, ${loc.longitude}")
            lastLocationJson = JSONObject()
                .put("lat", loc.latitude)
                .put("lon", loc.longitude)
                .put("accuracy", loc.accuracy)
                .put("time", loc.time)
                .toString()
            EventBus.location(loc.latitude, loc.longitude, loc.accuracy, loc.time)
        }
    }

    override fun onCreate() {
        super.onCreate()
        DebugLog.log(this, "MonitorService", "onCreate")
        startForeground(NOTIF_ID, buildNotification())

        // Kamera TIDAK dinyalakan di sini — hanya disiapkan (attach lifecycle owner). Kamera
        // baru benar-benar aktif saat ada permintaan foto/video lewat HTTP, lalu mati lagi
        // setelah selesai. Ini yang membuat service ini ringan dipakai sepanjang hari.
        camera = CameraFrameProvider(this).also { it.attach(this) }
        liveCamera = LiveCameraSession(this).also { it.attach(this) }

        val username = Prefs.username(this)
        val password = Prefs.password(this)
        server = HttpServer(Prefs.PORT, this, username, password, camera!!, liveCamera!!) { lastLocationJson }
        try {
            server?.start(NanoHTTPDTimeoutMs, false)
            DebugLog.log(this, "MonitorService", "Server HTTP jalan di port ${Prefs.PORT}")
        } catch (e: Exception) {
            DebugLog.logThrowable(this, "MonitorService", e)
        }

        fused = LocationServices.getFusedLocationProviderClient(this)
        startLocationUpdates()
    }

    private fun startLocationUpdates() {
        val fineGranted = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val bgGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        DebugLog.log(this, "MonitorService", "Izin lokasi: fine=$fineGranted background=$bgGranted")
        if (!fineGranted) {
            DebugLog.log(this, "MonitorService", "Lokasi TIDAK dimulai: izin ACCESS_FINE_LOCATION belum ada")
            return
        }
        if (!bgGranted) {
            DebugLog.log(this, "MonitorService", "PERINGATAN: izin lokasi latar belakang belum ada — " +
                "update lokasi kemungkinan berhenti begitu app ditutup/dibackground")
        }
        val req = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 30_000L)
            .setMinUpdateIntervalMillis(15_000L)
            .build()
        try {
            fused.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
            DebugLog.log(this, "MonitorService", "requestLocationUpdates terpasang")
        } catch (e: Exception) {
            DebugLog.logThrowable(this, "MonitorService", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onDestroy() {
        DebugLog.log(this, "MonitorService", "onDestroy (service dihentikan)")
        server?.stop()
        liveCamera?.stop()
        if (::fused.isInitialized) fused.removeLocationUpdates(locationCallback)
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    private fun buildNotification(): Notification {
        val channelId = "monitor_service"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(channelId, "Remote Monitor aktif", NotificationManager.IMPORTANCE_LOW)
            mgr.createNotificationChannel(ch)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Remote Monitor aktif")
            .setContentText("Server pemantauan berjalan di latar belakang")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTIF_ID = 42
        private const val NanoHTTPDTimeoutMs = 60_000
    }
}
