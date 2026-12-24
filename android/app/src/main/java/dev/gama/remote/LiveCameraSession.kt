// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicReference

/**
 * Mode "Nonton Live": BEDA dari CameraFrameProvider (foto/video sekali ambil lalu mati).
 * Di sini kamera tetap menyala SELAMA iPhone aktif meminta frame (polling berulang), dan
 * mati otomatis sendiri kalau tidak ada permintaan selama beberapa detik — jadi tidak
 * menguras baterai kalau lupa ditutup, tapi tetap terasa "live" selama ditonton.
 */
class LiveCameraSession(private val ctx: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val idleHandler = Handler(Looper.getMainLooper())
    private var owner: LifecycleOwner? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private val latestFrame = AtomicReference<ByteArray?>(null)

    @Volatile private var active = false
    @Volatile private var currentFacingFront = false
    @Volatile private var lastRequestAt = 0L

    private val idleRunnable = Runnable {
        if (active && System.currentTimeMillis() - lastRequestAt >= IDLE_TIMEOUT_MS) {
            DebugLog.log(ctx, "LiveCamera", "Tidak ada permintaan ${IDLE_TIMEOUT_MS / 1000}s, live dihentikan otomatis")
            stop()
        }
    }

    fun attach(owner: LifecycleOwner) {
        this.owner = owner
    }

    /** Dipanggil berulang-ulang oleh polling iPhone. Memulai kamera kalau belum aktif. */
    fun requestFrame(useFrontCamera: Boolean): ByteArray? {
        lastRequestAt = System.currentTimeMillis()
        if (!active || currentFacingFront != useFrontCamera) {
            start(useFrontCamera)
        }
        idleHandler.removeCallbacks(idleRunnable)
        idleHandler.postDelayed(idleRunnable, IDLE_TIMEOUT_MS)
        return latestFrame.get()
    }

    fun stop() {
        mainHandler.post {
            try {
                cameraProvider?.unbindAll()
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "LiveCamera", t)
            }
            active = false
            latestFrame.set(null)
        }
        idleHandler.removeCallbacks(idleRunnable)
    }

    private fun start(useFrontCamera: Boolean) {
        val owner = this.owner ?: run {
            DebugLog.log(ctx, "LiveCamera", "start gagal: owner belum di-attach")
            return
        }
        mainHandler.post {
            try {
                val provider = ProcessCameraProvider.getInstance(ctx).get()
                cameraProvider = provider
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(ContextCompat.getMainExecutor(ctx)) { image -> onFrame(image) }
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                               else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(owner, selector, analysis)
                currentFacingFront = useFrontCamera
                active = true
                DebugLog.log(ctx, "LiveCamera", "Live dimulai (front=$useFrontCamera)")
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "LiveCamera", t)
                active = false
            }
        }
    }

    private fun onFrame(image: ImageProxy) {
        try {
            val jpeg = yuv420ToJpeg(image)
            if (jpeg != null) latestFrame.set(jpeg)
        } catch (t: Throwable) {
            // Satu frame gagal dikonversi tidak boleh mematikan seluruh service (lihat insiden
            // force-close sebelumnya) — cukup dilewati.
            Log.e("LiveCamera", "Gagal konversi frame live, dilewati", t)
        } finally {
            image.close()
        }
    }

    /** Sama persis dengan konversi yang sudah terbukti aman di CameraFrameProvider versi awal:
     *  memperhitungkan rowStride/pixelStride supaya tidak crash di perangkat dengan padding
     *  kamera yang tidak standar (mis. sejumlah HP Samsung). */
    private fun yuv420ToJpeg(image: ImageProxy): ByteArray? {
        if (image.format != ImageFormat.YUV_420_888) return null
        val width = image.width
        val height = image.height
        val nv21 = ByteArray(width * height * 3 / 2)
        var pos = 0

        val yPlane = image.planes[0]
        val yBuffer = yPlane.buffer
        if (yPlane.pixelStride == 1 && yPlane.rowStride == width) {
            yBuffer.get(nv21, 0, width * height)
            pos = width * height
        } else {
            val row = ByteArray(yPlane.rowStride)
            for (r in 0 until height) {
                val readSize = minOf(yPlane.rowStride, yBuffer.remaining())
                yBuffer.get(row, 0, readSize)
                for (c in 0 until width) nv21[pos++] = row[c * yPlane.pixelStride]
            }
        }

        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer
        val chromaHeight = height / 2
        val chromaWidth = width / 2
        val uRow = ByteArray(uPlane.rowStride)
        val vRow = ByteArray(vPlane.rowStride)
        for (r in 0 until chromaHeight) {
            val uReadSize = minOf(uPlane.rowStride, uBuffer.remaining())
            uBuffer.get(uRow, 0, uReadSize)
            val vReadSize = minOf(vPlane.rowStride, vBuffer.remaining())
            vBuffer.get(vRow, 0, vReadSize)
            for (c in 0 until chromaWidth) {
                nv21[pos++] = vRow[c * vPlane.pixelStride]
                nv21[pos++] = uRow[c * uPlane.pixelStride]
            }
        }

        val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
        val out = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, width, height), 60, out)
        return out.toByteArray()
    }

    companion object {
        private const val IDLE_TIMEOUT_MS = 6000L
    }
}
