// SPDX-License-Identifier: MIT
package dev.gama.remote

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.camera.core.CameraSelector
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
 * Rekam video singkat sesuai permintaan (bukan terus-menerus). Memakai kembali
 * ProcessCameraProvider dari CameraFrameProvider, tapi melepas use case foto dulu selama
 * merekam karena menggabungkan ImageAnalysis + VideoCapture bisa melebihi batas kombinasi
 * use case di sejumlah perangkat kelas bawah.
 */
class VideoRecorder(private val ctx: Context, private val camera: CameraFrameProvider) {
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Blocking: dipanggil dari thread server (BUKAN main thread). Mengembalikan file hasil atau null kalau gagal. */
    fun recordBlocking(owner: LifecycleOwner, facing: Facing, seconds: Int): File? {
        camera.pauseForVideo()
        val outFile = File(ctx.cacheDir, "clip_${System.currentTimeMillis()}.mp4")
        val latch = CountDownLatch(1)
        var success = false
        var recording: Recording? = null

        mainHandler.post {
            try {
                val provider = camera.providerOrNull() ?: ProcessCameraProvider.getInstance(ctx).get()
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.SD))
                    .build()
                val videoCapture = VideoCapture.withOutput(recorder)
                val selector = if (facing == Facing.FRONT) CameraSelector.DEFAULT_FRONT_CAMERA
                               else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(owner, selector, videoCapture)

                val options = FileOutputOptions.Builder(outFile).build()
                recording = videoCapture.output.prepareRecording(ctx, options)
                    .start(ContextCompat.getMainExecutor(ctx)) { event ->
                        if (event is VideoRecordEvent.Finalize) {
                            success = !event.hasError()
                            if (!success) {
                                DebugLog.log(ctx, "VideoRecorder", "Finalize error: ${event.error}")
                            }
                            latch.countDown()
                        }
                    }
                DebugLog.log(ctx, "VideoRecorder", "Mulai rekam ${seconds}s facing=$facing")
                mainHandler.postDelayed({ recording?.stop() }, seconds * 1000L)
            } catch (t: Throwable) {
                DebugLog.logThrowable(ctx, "VideoRecorder", t)
                latch.countDown()
            }
        }

        val finished = latch.await((seconds + 10).toLong(), TimeUnit.SECONDS)
        // Lepas VideoCapture lagi supaya kamera bebas dipakai mode foto berikutnya.
        mainHandler.post {
            try { camera.providerOrNull()?.unbindAll() } catch (_: Exception) {}
        }
        return if (finished && success && outFile.exists() && outFile.length() > 0) outFile else null
    }
}
