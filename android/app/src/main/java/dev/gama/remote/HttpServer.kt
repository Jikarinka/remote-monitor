// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.util.Log
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.io.IOException

/**
 * Server lokal di HP Android. Kamera bersifat SESUAI PERMINTAAN (bukan live stream terus-
 * menerus) supaya tidak membebani baterai: setiap panggilan /camera/photo atau /camera/video
 * menyalakan kamera sebentar, mengambil hasil, lalu mematikannya lagi. Semua endpoint butuh
 * ?token=... yang cocok dengan token yang ditampilkan di layar MainActivity.
 */
class HttpServer(
    port: Int,
    private val token: String,
    private val camera: CameraFrameProvider,
    private val lastLocation: () -> String?
) : NanoWSD(port) {

    private fun tokenOk(session: IHTTPSession): Boolean =
        session.parms["token"] == token

    private fun useFrontCamera(session: IHTTPSession): Boolean =
        session.parms["camera"]?.lowercase() == "front"

    override fun serveHttp(session: IHTTPSession): Response {
        val uri = session.uri
        if (!tokenOk(session)) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "token salah")
        }
        return when (uri) {
            "/health" -> newFixedLengthResponse("ok")
            "/camera/photo" -> servePhoto(session)
            "/camera/video" -> serveVideo(session)
            "/location" -> newFixedLengthResponse(Response.Status.OK, "application/json", lastLocation() ?: "{}")
            else -> super.serveHttp(session)
        }
    }

    private fun servePhoto(session: IHTTPSession): Response {
        val jpg = camera.takePhoto(useFrontCamera(session))
        return if (jpg == null) {
            newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "gagal ambil foto, lihat log diagnostik")
        } else {
            newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(jpg), jpg.size.toLong())
        }
    }

    private fun serveVideo(session: IHTTPSession): Response {
        val seconds = session.parms["seconds"]?.toIntOrNull() ?: 5
        val file = camera.recordVideo(useFrontCamera(session), seconds)
        return if (file == null || !file.exists()) {
            newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "gagal rekam video, lihat log diagnostik")
        } else {
            val resp = newFixedLengthResponse(Response.Status.OK, "video/mp4", FileInputStream(file), file.length())
            resp.addHeader("Cache-Control", "no-store")
            resp
        }
    }

    override fun openWebSocket(handshake: IHTTPSession): WebSocket {
        return object : WebSocket(handshake) {
            val listener: (String) -> Unit = { msg -> try { send(msg) } catch (_: IOException) {} }

            override fun onOpen() {
                if (!tokenOk(handshake)) {
                    try { close(WebSocketFrame.CloseCode.PolicyViolation, "token salah", false) } catch (_: IOException) {}
                    return
                }
                EventBus.subscribe(listener)
            }

            override fun onClose(code: WebSocketFrame.CloseCode?, reason: String?, initiatedByRemote: Boolean) {
                EventBus.unsubscribe(listener)
            }

            override fun onMessage(message: WebSocketFrame) {}
            override fun onPong(pong: WebSocketFrame) {}
            override fun onException(exception: IOException) { EventBus.unsubscribe(listener) }
        }
    }
}
