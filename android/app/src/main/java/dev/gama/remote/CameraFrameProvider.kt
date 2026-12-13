// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Kontrol kamera "sekali pakai" (bukan live streaming terus-menerus): foto dan video diambil
 * sesuai permintaan lewat HTTP, kamera dilepas lagi (unbind) setelah selesai supaya tidak
 * membebani baterai/CPU HP Android saat tidak dipakai — sesuai permintaan: seperti app kamera
 * pada umumnya (pilih depan/belakang, lalu foto atau rekam), bukan CCTV yang menyala terus.
 *
 * Dipanggil dari thread server HTTP (bukan main thread), sementara semua operasi CameraX WAJIB
 * dijalankan di main thread. Karena itu tiap method di sini memblokir thread pemanggil lewat
 * CountDownLatch sambil pekerjaan sesungguhnya dikerjakan di main thread via Handler — supaya
 * pemanggil (HttpServer) tetap bisa menunggu hasilnya secara sinkron seperti kode biasa.
 */
class CameraFrameProvider(private val ctx: Context, private val owner: LifecycleOwner) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cameraProvider: ProcessCameraProvider? = null
    @Volatile private var activeRecording: Recording? = null

    fun takePhoto(facing: Int, timeoutMs: Long = 10_000): ByteArray? {
        val latch = CountDownLatch(1)
        var result: ByteArray? = null
        main.post {
            try {
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    try {
                        val provider = future.get()
                        cameraProvider = provider
                        val capture = ImageCapture.Builder().build()
                        val selector = CameraSelector.Builder().requireLensFacing(facing).build()
                        provider.unbindAll()
                        provider.bindToLifecycle(owner, selector, capture)
                        capture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                try {
                                    val buffer = image.planes[0].buffer
                                    val bytes = ByteArray(buffer.remaining())
                                    buffer.get(bytes)
                                    result = bytes
                                } finally {
                                    image.close()
                                    provider.unbindAll() // lepas kamera lagi, tidak dibiarkan menyala
                                    latch.countDown()
                                }
                            }
                            override fun onError(exception: ImageCaptureException) {
                                DebugLog.logThrowable(ctx, "Camera", exception)
                                provider.unbindAll()
                                latch.countDown()
                            }
                        })
                    } catch (t: Throwable) {
                        DebugLog.logThrowable(ctx, "Camera", t)
                        latch.countDown()
                    }
                }, ContextCompat.getMainExecutor(ctx))
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "Camera", t)
                latch.countDown()
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return result
    }

    fun startVideo(facing: Int, outputFile: File, timeoutMs: Long = 10_000): Boolean {
        val latch = CountDownLatch(1)
        var started = false
        main.post {
            try {
                val future = ProcessCameraProvider.getInstance(ctx)
                future.addListener({
                    try {
                        val provider = future.get()
                        cameraProvider = provider
                        val recorder = Recorder.Builder()
                            .setQualitySelector(QualitySelector.from(Quality.SD))
                            .build()
                        val videoCapture = VideoCapture.withOutput(recorder)
                        val selector = CameraSelector.Builder().requireLensFacing(facing).build()
                        provider.unbindAll()
                        provider.bindToLifecycle(owner, selector, videoCapture)
                        val outputOptions = FileOutputOptions.Builder(outputFile).build()
                        activeRecording = videoCapture.output
                            .prepareRecording(ctx, outputOptions)
                            .start(ContextCompat.getMainExecutor(ctx)) { event ->
                                when (event) {
                                    is VideoRecordEvent.Start -> DebugLog.log(ctx, "Camera", "Rekam video dimulai")
                                    is VideoRecordEvent.Finalize -> DebugLog.log(
                                        ctx, "Camera", "Rekam video selesai, error=${event.hasError()}"
                                    )
                                    else -> {}
                                }
                            }
                        started = true
                    } catch (t: Throwable) {
                        DebugLog.logThrowable(ctx, "Camera", t)
                    } finally {
                        latch.countDown()
                    }
                }, ContextCompat.getMainExecutor(ctx))
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "Camera", t)
                latch.countDown()
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return started
    }

    fun stopVideo(timeoutMs: Long = 5_000): Boolean {
        val latch = CountDownLatch(1)
        main.post {
            try {
                activeRecording?.stop()
                activeRecording = null
                cameraProvider?.unbindAll() // lepas kamera lagi setelah rekam selesai
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "Camera", t)
            } finally {
                latch.countDown()
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return true
    }
}
