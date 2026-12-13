// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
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
 * Menangkap frame kamera belakang dan menyimpan JPEG terbaru di memori.
 * Dipakai oleh server HTTP untuk live view (MJPEG) dan snapshot sekali tembak.
 */
class CameraFrameProvider(private val ctx: Context) {
    private val latest = AtomicReference<ByteArray?>(null)
    private var cameraProvider: ProcessCameraProvider? = null

    fun latestJpeg(): ByteArray? = latest.get()

    fun start(owner: LifecycleOwner, useFrontCamera: Boolean = false) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(ContextCompat.getMainExecutor(ctx)) { image -> onFrame(image) }
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                               else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(owner, selector, analysis)
                DebugLog.log(ctx, "Camera", "bindToLifecycle sukses (front=$useFrontCamera)")
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "Camera", t)
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun stop() {
        cameraProvider?.unbindAll()
    }

    private fun onFrame(image: ImageProxy) {
        try {
            val jpeg = yuv420ToJpeg(image)
            if (jpeg != null) latest.set(jpeg)
        } catch (t: Throwable) {
            // Sengaja menangkap SEMUA exception (bukan cuma IOException): ini callback dari
            // thread kamera milik CameraX, dan exception tak tertangani di thread mana pun bisa
            // mematikan seluruh proses app di Android. Lebih baik satu frame dilewati daripada
            // seluruh service (notifikasi+lokasi) ikut mati gara-gara satu frame kamera gagal.
            Log.e("CameraFrameProvider", "Gagal konversi frame, dilewati", t)
        } finally {
            image.close()
        }
    }

    /**
     * Konversi YUV_420_888 -> NV21 yang memperhitungkan rowStride & pixelStride tiap plane.
     * Banyak perangkat (termasuk sejumlah HP Samsung) memberi padding di akhir baris atau
     * menyisipkan byte U/V berselang-seling (pixelStride=2); mengabaikan ini menyebabkan ukuran
     * array tidak cocok dan bisa membuat YuvImage/compressToJpeg melempar exception di tengah
     * proses -> app force-close persis seperti yang terjadi.
     */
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
                // Urutan NV21 adalah V lalu U.
                nv21[pos++] = vRow[c * vPlane.pixelStride]
                nv21[pos++] = uRow[c * uPlane.pixelStride]
            }
        }

        val yuvImage = YuvImage(nv21, ImageFormat.NV21, width, height, null)
        val out = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, width, height), 70, out)
        return out.toByteArray()
    }
}
