// SPDX-License-Identifier: MIT
package dev.gama.remote

import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArraySet

/** Menyebarkan event (notifikasi, lokasi) ke semua klien WebSocket yang terhubung. */
object EventBus {
    private val listeners = CopyOnWriteArraySet<(String) -> Unit>()

    fun subscribe(l: (String) -> Unit) = listeners.add(l)
    fun unsubscribe(l: (String) -> Unit) = listeners.remove(l)

    fun publish(json: JSONObject) {
        val s = json.toString()
        for (l in listeners) l(s)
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
