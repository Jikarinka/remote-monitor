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
 * ?user=...&pass=... yang cocok dengan username/password yang diatur di layar MainActivity.
 */
class HttpServer(
    port: Int,
    private val ctx: android.content.Context,
    private val username: String,
    private val password: String,
    private val camera: CameraFrameProvider,
    private val liveCamera: LiveCameraSession,
    private val lastLocation: () -> String?
) : NanoWSD(port) {

    private fun credentialsOk(session: IHTTPSession): Boolean =
        session.parms["user"] == username && session.parms["pass"] == password

    private fun useFrontCamera(session: IHTTPSession): Boolean =
        session.parms["camera"]?.lowercase() == "front"

    override fun serveHttp(session: IHTTPSession): Response {
        val uri = session.uri
        if (uri.startsWith("/camera")) {
            DebugLog.log(ctx, "HttpServer", "Request masuk: $uri parms=${session.parms}")
        }
        if (!credentialsOk(session)) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "username/password salah")
        }
        return when (uri) {
            "/health" -> newFixedLengthResponse("ok")
            "/camera/photo" -> servePhoto(session)
            "/camera/video" -> serveVideo(session)
            "/camera/live/frame" -> serveLiveFrame(session)
            "/camera/live/stop" -> {
                liveCamera.stop()
                DebugLog.log(ctx, "HttpServer", "Live dihentikan manual oleh iPhone")
                newFixedLengthResponse("ok")
            }
            "/location" -> newFixedLengthResponse(Response.Status.OK, "application/json", lastLocation() ?: "{}")
            "/notifications/history" -> newFixedLengthResponse(
                Response.Status.OK, "application/json", NotifHistory.readAllAsJsonArrayString(ctx)
            )
            "/system/update" -> serveUpdate(session)
            else -> {
                if (uri.startsWith("/camera")) {
                    DebugLog.log(ctx, "HttpServer", "URI tidak cocok di router: '$uri' -> 404")
                }
                super.serveHttp(session)
            }
        }
    }

    private fun servePhoto(session: IHTTPSession): Response {
        val front = useFrontCamera(session)
        DebugLog.log(ctx, "HttpServer", "servePhoto: raw camera param = '${session.parms["camera"]}' -> useFrontCamera=$front")
        val jpg = camera.takePhoto(front)
        return if (jpg == null) {
            newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "gagal ambil foto, lihat log diagnostik")
        } else {
            newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(jpg), jpg.size.toLong())
        }
    }

    private fun serveVideo(session: IHTTPSession): Response {
        val front = useFrontCamera(session)
        val seconds = session.parms["seconds"]?.toIntOrNull() ?: 5
        DebugLog.log(ctx, "HttpServer", "serveVideo: raw camera param = '${session.parms["camera"]}' -> useFrontCamera=$front, seconds=$seconds")
        val t0 = System.currentTimeMillis()
        val file = camera.recordVideo(front, seconds)
        DebugLog.log(ctx, "HttpServer", "recordVideo kembali setelah ${System.currentTimeMillis() - t0}ms")
        return if (file == null || !file.exists()) {
            DebugLog.log(ctx, "HttpServer", "serveVideo: file null/tidak ada -> 503")
            newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "gagal rekam video, lihat log diagnostik")
        } else {
            DebugLog.log(ctx, "HttpServer", "serveVideo: MULAI kirim file ${file.length()} byte ke iPhone (jam sekarang: ${System.currentTimeMillis()})")
            val resp = newFixedLengthResponse(Response.Status.OK, "video/mp4", FileInputStream(file), file.length())
            resp.addHeader("Cache-Control", "no-store")
            resp
        }
    }

    /** Dipanggil berulang-ulang (polling) selama iPhone menampilkan mode Nonton Live. */
    private fun serveLiveFrame(session: IHTTPSession): Response {
        val front = useFrontCamera(session)
        val jpg = liveCamera.requestFrame(front)
        return if (jpg == null) {
            newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "kamera live belum siap, coba lagi sesaat")
        } else {
            val resp = newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(jpg), jpg.size.toLong())
            resp.addHeader("Cache-Control", "no-store")
            resp
        }
    }

    /**
     * Dipicu dari tombol "Perbarui Aplikasi Android" di app iPhone. Dibalas segera (tidak
     * menunggu instalasi selesai, karena itu butuh dialog konfirmasi sistem yang ditangani
     * terpisah oleh UpdateAccessibilityService) supaya iPhone tidak menunggu lama.
     */
    private fun serveUpdate(session: IHTTPSession): Response {
        val url = session.parms["url"]
        if (url.isNullOrBlank()) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "parameter url wajib diisi")
        }
        DebugLog.log(ctx, "HttpServer", "Perintah update diterima dari iPhone: $url")
        Thread({ UpdateManager.downloadAndInstall(ctx, url) }, "update-thread").apply { isDaemon = true }.start()
        return newFixedLengthResponse(
            Response.Status.OK, "text/plain",
            "Update dimulai di latar belakang. Pastikan Accessibility Service aktif dan HP tidak terkunci."
        )
    }

    override fun openWebSocket(handshake: IHTTPSession): WebSocket {
        return object : WebSocket(handshake) {
            val listener: (String) -> Unit = { msg -> try { send(msg) } catch (_: IOException) {} }

            override fun onOpen() {
                if (!credentialsOk(handshake)) {
                    try { close(WebSocketFrame.CloseCode.PolicyViolation, "username/password salah", false) } catch (_: IOException) {}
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
