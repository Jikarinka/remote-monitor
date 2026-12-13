// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.util.Log
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Menyebarkan event (notifikasi, lokasi) ke semua klien WebSocket yang terhubung.
 *
 * Pengiriman SELALU dilakukan di satu background thread khusus, bukan di thread pemanggil.
 * Ini wajib: publish() bisa dipanggil dari main thread (mis. location callback lewat
 * Looper.getMainLooper()), dan mengirim lewat socket WebSocket langsung dari main thread
 * dilarang keras oleh Android (NetworkOnMainThreadException -> app force-close).
 */
object EventBus {
    private val listeners = CopyOnWriteArraySet<(String) -> Unit>()
    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "EventBus-dispatch").apply { isDaemon = true }
    }

    fun subscribe(l: (String) -> Unit) = listeners.add(l)
    fun unsubscribe(l: (String) -> Unit) = listeners.remove(l)

    fun publish(json: JSONObject) {
        val s = json.toString()
        dispatcher.execute {
            for (l in listeners) {
                try {
                    l(s)
                } catch (t: Throwable) {
                    // Satu listener gagal (mis. socket klien sudah putus) tidak boleh
                    // menghentikan listener lain atau mematikan thread dispatcher ini.
                    Log.e("EventBus", "listener gagal", t)
                }
            }
        }
    }

    fun notification(pkg: String, title: String?, text: String?, postedAt: Long) {
        publish(
            JSONObject()
                .put("type", "notification")
                .put("package", pkg)
                .put("title", title ?: "")
                .put("text", text ?: "")
                .put("time", postedAt)
        )
    }

    fun location(lat: Double, lon: Double, accuracy: Float, time: Long) {
        publish(
            JSONObject()
                .put("type", "location")
                .put("lat", lat)
                .put("lon", lon)
                .put("accuracy", accuracy)
                .put("time", time)
        )
    }
}
