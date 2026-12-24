// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.lifecycle.LifecycleOwner
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Kamera dipakai SESUAI PERMINTAAN SAJA (foto sekali jepret, atau video berdurasi pendek),
 * bukan streaming terus-menerus. Kamera baru dinyalakan saat ada permintaan dari iPhone, lalu
 * dimatikan lagi begitu selesai — supaya tidak membebani baterai/CPU HP Android saat tidak
 * sedang dipakai.
 *
 * Semua pemanggilan CameraX (bind/unbind/capture) WAJIB terjadi di main thread, tapi fungsi di
 * sini dipanggil dari thread server HTTP. Karena itu kerja sebenarnya dikirim ke main thread
 * lewat Handler, dan thread pemanggil menunggu hasilnya lewat CountDownLatch (dengan timeout,
 * supaya server tidak macet selamanya kalau kamera gagal).
 */
class CameraFrameProvider(private val ctx: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var owner: LifecycleOwner? = null

    fun attach(owner: LifecycleOwner) {
        this.owner = owner
    }

    /** Ambil satu foto. useFrontCamera=true pakai kamera depan, false pakai kamera belakang. */
    fun takePhoto(useFrontCamera: Boolean, timeoutMs: Long = 10_000): ByteArray? {
        DebugLog.log(ctx, "Camera", "takePhoto DIPANGGIL dengan useFrontCamera=$useFrontCamera")
        val latch = CountDownLatch(1)
        var result: ByteArray? = null
        mainHandler.post {
            val owner = this.owner
            if (owner == null) {
                DebugLog.log(ctx, "Camera", "takePhoto gagal: owner belum di-attach")
                latch.countDown()
                return@post
            }
            try {
                val provider = ProcessCameraProvider.getInstance(ctx).get()
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                               else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(owner, selector, capture)
                capture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        try {
                            // Output default ImageCapture sudah JPEG, bukan YUV mentah — tidak
                            // perlu konversi rumit seperti versi streaming sebelumnya.
                            val buf = image.planes[0].buffer
                            val bytes = ByteArray(buf.remaining())
                            buf.get(bytes)
                            result = bytes
                            DebugLog.log(ctx, "Camera", "Foto sukses, ${bytes.size} byte, front=$useFrontCamera")
                        } finally {
                            image.close()
                            provider.unbindAll()
                            latch.countDown()
                        }
                    }

                    override fun onError(exc: ImageCaptureException) {
                        DebugLog.logThrowable(ctx, "Camera", exc)
                        provider.unbindAll()
                        latch.countDown()
                    }
                })
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "Camera", t)
                latch.countDown()
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return result
    }

    /** Rekam video selama [seconds] detik (dibatasi 1..30), dengan audio kalau izin RECORD_AUDIO ada. Return file mp4 atau null kalau gagal. */
    fun recordVideo(useFrontCamera: Boolean, seconds: Int, timeoutMs: Long = 40_000): File? {
        DebugLog.log(ctx, "Camera", "recordVideo DIPANGGIL dengan useFrontCamera=$useFrontCamera, seconds=$seconds")
        val clamped = seconds.coerceIn(1, 30)
        val latch = CountDownLatch(1)
        var resultFile: File? = null
        mainHandler.post {
            val owner = this.owner
            if (owner == null) {
                DebugLog.log(ctx, "Camera", "recordVideo gagal: owner belum di-attach")
                latch.countDown()
                return@post
            }
            try {
                val provider = ProcessCameraProvider.getInstance(ctx).get()
                // Kualitas SD (bukan default/HIGHEST) — video pemantauan tidak perlu resolusi
                // tinggi, dan file yang jauh lebih kecil mempercepat transfer lewat Tailscale
                // secara signifikan (ini kemungkinan besar penyebab "video 30 detik butuh 3-5
                // menit untuk diterima" — bukan soal perekamannya, tapi ukuran filenya).
                val recorder = Recorder.Builder()
                    .setQualitySelector(androidx.camera.video.QualitySelector.from(androidx.camera.video.Quality.SD))
                    .build()
                val recordStartedAt = System.currentTimeMillis()
                val videoCapture = VideoCapture.withOutput(recorder)
                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA
                               else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(owner, selector, videoCapture)

                val outFile = File(ctx.cacheDir, "capture_${System.currentTimeMillis()}.mp4")
                val options = FileOutputOptions.Builder(outFile).build()
                val audioGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                    ctx, android.Manifest.permission.RECORD_AUDIO
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!audioGranted) {
                    DebugLog.log(ctx, "Camera", "PERINGATAN: izin RECORD_AUDIO belum ada, video akan tanpa suara")
                }
                var pending = videoCapture.output.prepareRecording(ctx, options)
                if (audioGranted) {
                    @SuppressLint("MissingPermission")
                    pending = pending.withAudioEnabled()
                }
                val onEvent = Consumer<VideoRecordEvent> { event ->
                    if (event is VideoRecordEvent.Finalize) {
                        if (!event.hasError()) {
                            resultFile = outFile
                            val totalMs = System.currentTimeMillis() - recordStartedAt
                            DebugLog.log(ctx, "Camera", "Video sukses: ${outFile.length()} byte, target ${clamped}s, " +
                                "waktu rekam+proses di Android ${totalMs}ms, front=$useFrontCamera, audio=$audioGranted")
                        } else {
                            DebugLog.log(ctx, "Camera", "Video gagal, errorCode=${event.error}")
                        }
                        provider.unbindAll()
                        latch.countDown()
                    }
                }
                val recording = pending.start(ContextCompat.getMainExecutor(ctx), onEvent)
                mainHandler.postDelayed({ recording.stop() }, clamped * 1000L)
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "Camera", t)
                latch.countDown()
            }
        }
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return resultFile
    }
}
