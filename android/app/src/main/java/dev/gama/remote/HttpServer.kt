// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.util.Log
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import androidx.camera.core.CameraSelector

/**
 * Server lokal di HP Android: foto/video kamera sesuai permintaan (bukan live streaming terus-
 * menerus), lokasi terakhir, dan event real-time (notifikasi + lokasi) lewat WebSocket. Semua
 * endpoint butuh ?token=... yang cocok dengan token yang ditampilkan di layar MainActivity.
 */
class HttpServer(
    port: Int,
    private val token: String,
    private val camera: CameraFrameProvider,
    private val videoFile: File,
    private val lastLocation: () -> String?
) : NanoWSD(port) {

    private fun tokenOk(session: IHTTPSession): Boolean =
        session.parms["token"] == token

    private fun parseFacing(value: String?): Int =
        if (value == "front") CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK

    override fun serveHttp(session: IHTTPSession): Response {
        val uri = session.uri
        if (!tokenOk(session)) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "token salah")
        }
        return when (uri) {
            "/health" -> newFixedLengthResponse("ok")
            "/camera/photo" -> {
                val facing = parseFacing(session.parms["facing"])
                val jpg = camera.takePhoto(facing)
                if (jpg == null) newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "gagal ambil foto")
                else newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(jpg), jpg.size.toLong())
            }
            "/camera/video/start" -> {
                val facing = parseFacing(session.parms["facing"])
                val ok = camera.startVideo(facing, videoFile)
                newFixedLengthResponse(
                    Response.Status.OK, "application/json",
                    "{\"status\":\"${if (ok) "recording" else "error"}\"}"
                )
            }
            "/camera/video/stop" -> {
                camera.stopVideo()
                newFixedLengthResponse(Response.Status.OK, "application/json", "{\"status\":\"stopped\"}")
            }
            "/camera/video/latest.mp4" -> {
                if (!videoFile.exists() || videoFile.length() == 0L) {
                    newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "belum ada video")
                } else {
                    newFixedLengthResponse(Response.Status.OK, "video/mp4", FileInputStream(videoFile), videoFile.length())
                }
            }
            "/location" -> newFixedLengthResponse(Response.Status.OK, "application/json", lastLocation() ?: "{}")
            else -> super.serveHttp(session)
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
