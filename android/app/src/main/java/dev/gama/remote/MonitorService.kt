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
 * lokal (kamera + lokasi + event), memperbarui lokasi berkala, dan tetap hidup lewat notifikasi
 * foreground (wajib dari Android 8+) serta BootReceiver (hidup lagi setelah restart HP).
 */
class MonitorService : LifecycleService() {

    private var server: HttpServer? = null
    private var camera: CameraFrameProvider? = null
    private lateinit var fused: FusedLocationProviderClient
    private var lastLocationJson: String? = null

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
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
        startForeground(NOTIF_ID, buildNotification())

        camera = CameraFrameProvider(this).also { it.start(this) }

        val token = Prefs.token(this)
        server = HttpServer(Prefs.PORT, token, camera!!) { lastLocationJson }
        try {
            server?.start(NanoHTTPDTimeoutMs, false)
        } catch (e: Exception) {
            // Port mungkin dipakai proses sebelumnya yang belum mati; service tetap hidup,
            // notifikasi & lokasi tetap dikirim lewat EventBus walau server HTTP gagal start.
        }

        fused = LocationServices.getFusedLocationProviderClient(this)
        startLocationUpdates()
    }

    private fun startLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val req = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 30_000L)
            .setMinUpdateIntervalMillis(15_000L)
            .build()
        fused.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_STICKY
    }

    override fun onDestroy() {
        server?.stop()
        camera?.stop()
        if (::fused.isInitialized) fused.removeLocationUpdates(locationCallback)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        super.onBind(intent ?: Intent())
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
