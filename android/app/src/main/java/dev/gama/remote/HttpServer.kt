// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.util.Log
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Server lokal di HP Android: menyajikan snapshot/live kamera (MJPEG), lokasi terakhir,
 * dan event real-time (notifikasi + lokasi) lewat WebSocket. Semua endpoint butuh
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

    override fun serveHttp(session: IHTTPSession): Response {
        val uri = session.uri
        if (!tokenOk(session)) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "token salah")
        }
        return when (uri) {
            "/health" -> newFixedLengthResponse("ok")
            "/camera/snapshot.jpg" -> {
                val jpg = camera.latestJpeg()
                if (jpg == null) newFixedLengthResponse(Response.Status.SERVICE_UNAVAILABLE, "text/plain", "belum ada frame")
                else newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(jpg), jpg.size.toLong())
            }
            "/camera/mjpeg" -> mjpegResponse()
            "/location" -> newFixedLengthResponse(Response.Status.OK, "application/json", lastLocation() ?: "{}")
            else -> super.serveHttp(session)
        }
    }

    private fun mjpegResponse(): Response {
        val boundary = "remotemonitorframe"
        val pipeIn = java.io.PipedInputStream(1 shl 20)
        val pipeOut = java.io.PipedOutputStream(pipeIn)
        val thread = Thread {
            try {
                while (!Thread.currentThread().isInterrupted) {
                    val jpg = camera.latestJpeg()
                    if (jpg != null) {
                        val header = "--$boundary\r\nContent-Type: image/jpeg\r\nContent-Length: ${jpg.size}\r\n\r\n"
                        pipeOut.write(header.toByteArray())
                        pipeOut.write(jpg)
                        pipeOut.write("\r\n".toByteArray())
                        pipeOut.flush()
                    }
                    Thread.sleep(200) // ~5 fps, cukup untuk pemantauan dan hemat baterai/data
                }
            } catch (t: Throwable) {
                // Tangkap semua, bukan cuma IOException: thread ini terpisah dari thread utama,
                // dan exception tak tertangani di thread mana pun bisa mematikan seluruh proses.
                Log.e("HttpServer", "Stream MJPEG berhenti", t)
            } finally {
                try { pipeOut.close() } catch (_: IOException) {}
            }
        }
        thread.isDaemon = true
        thread.start()
        val resp = newChunkedResponse(Response.Status.OK, "multipart/x-mixed-replace; boundary=$boundary", pipeIn)
        resp.addHeader("Cache-Control", "no-store")
        return resp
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
