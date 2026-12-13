// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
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
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun stop() {
        cameraProvider?.unbindAll()
    }

    private fun onFrame(image: ImageProxy) {
        try {
            val jpeg = yuv420ToJpeg(image)
            if (jpeg != null) latest.set(jpeg)
        } finally {
            image.close()
        }
    }

    private fun yuv420ToJpeg(image: ImageProxy): ByteArray? {
        if (image.format != ImageFormat.YUV_420_888) return null
        val yBuf = image.planes[0].buffer
        val uBuf = image.planes[1].buffer
        val vBuf = image.planes[2].buffer
        val ySize = yBuf.remaining()
        val uSize = uBuf.remaining()
        val vSize = vBuf.remaining()
        val nv21 = ByteArray(ySize + uSize + vSize)
        yBuf.get(nv21, 0, ySize)
        vBuf.get(nv21, ySize, vSize)
        uBuf.get(nv21, ySize + vSize, uSize)
        val yuvImage = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
        val out = ByteArrayOutputStream()
        yuvImage.compressToJpeg(Rect(0, 0, image.width, image.height), 70, out)
        return out.toByteArray()
    }
}
