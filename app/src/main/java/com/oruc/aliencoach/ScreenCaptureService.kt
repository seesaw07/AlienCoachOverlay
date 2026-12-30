package com.oruc.aliencoach

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val workerThread = HandlerThread("AlienVisionCapture").apply { start() }
    private val workerHandler = Handler(workerThread.looper)
    private val captureBusy = AtomicBoolean(false)
    private val destroyed = AtomicBoolean(false)
    private val generation = AtomicLong(0L)
    private val inFlightBitmap = AtomicReference<Bitmap?>(null)
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            workerHandler.post {
                tearDownProjectionSafe()
                broadcast("Vision stopped — tap SCAN.", "STOP", armed = false, speak = "")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(2, notification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (destroyed.get()) return START_NOT_STICKY
        when (intent?.action) {
            ACTION_INIT_PROJECTION -> {
                consentInFlight.set(false)
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
                val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (code != Activity.RESULT_OK || data == null) {
                    broadcast("Projection denied — tap SCAN.", "DENIED", armed = false, speak = "")
                    return START_STICKY
                }
                armProjection(code, data)
            }
            ACTION_CAPTURE_NOW -> captureFrame(allowConsent = intent.getBooleanExtra(EXTRA_ALLOW_CONSENT, false))
        }
        return START_STICKY
    }

    private fun armProjection(code: Int, data: Intent) {
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        tearDownProjectionSafe()
        BoardVisionEngine.reset()

        val mp = try {
            mgr.getMediaProjection(code, data)
        } catch (se: SecurityException) {
            broadcast("Projection blocked: ${se.message ?: "SEC"}", "SEC", armed = false, speak = "")
            return
        }
        if (mp == null) {
            broadcast("Projection null — tap SCAN.", "NULL", armed = false, speak = "")
            return
        }

        projection = mp
        mp.registerCallback(projectionCallback, workerHandler)
        try {
            setupReader()
        } catch (t: Throwable) {
            tearDownProjectionSafe()
            broadcast("Display error: ${t.message ?: "VD"}", "VD", armed = false, speak = "")
            return
        }

        val gen = generation.incrementAndGet()
        broadcast("Vision armed.", "ARMED", armed = true, speak = "Vision armed.")
        workerHandler.postDelayed({
            if (!destroyed.get() && generation.get() == gen) {
                captureFrame(allowConsent = false)
            }
        }, 450L)
    }

    private fun setupReader() {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null

        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        virtualDisplay = projection?.createVirtualDisplay(
            "AlienVisionBoard",
            w,
            h,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            workerHandler
        )
    }

    private fun flushInFlightBitmap() {
        val cur = inFlightBitmap.getAndSet(null)
        if (cur != null && !cur.isRecycled) cur.recycle()
    }

    private fun cancelPendingCaptures() {
        workerHandler.removeCallbacksAndMessages(null)
        captureBusy.set(false)
    }

    private fun tearDownProjectionSafe() {
        generation.incrementAndGet()
        cancelPendingCaptures()
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        projection?.unregisterCallback(projectionCallback)
        projection?.stop()
        projection = null
        flushInFlightBitmap()
    }

    private fun imageToBitmap(img: Image): Bitmap {
        val plane = img.planes[0]
        val w = img.width
        val h = img.height
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * w
        val buf = plane.buffer
        buf.rewind()

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (rowPadding == 0 && pixelStride == 4) {
            out.copyPixelsFromBuffer(buf)
            return out
        }

        val pixels = IntArray(w * h)
        val rowBytes = ByteArray(rowStride)
        for (y in 0 until h) {
            val remaining = buf.remaining().coerceAtMost(rowStride)
            if (remaining <= 0) break
            buf.get(rowBytes, 0, remaining)
            var x = 0
            var offset = 0
            while (x < w && offset + 3 < remaining) {
                val r = rowBytes[offset].toInt() and 0xFF
                val g = rowBytes[offset + 1].toInt() and 0xFF
                val b = rowBytes[offset + 2].toInt() and 0xFF
                val a = rowBytes[offset + 3].toInt() and 0xFF
                pixels[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                offset += pixelStride
                x++
            }
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun captureFrame(allowConsent: Boolean) {
        if (destroyed.get() || consentInFlight.get()) return
        val reader = imageReader
        if (projection == null || reader == null) {
            if (!allowConsent) {
                broadcast("Unarmed — tap SCAN.", "UNARMED", armed = false, speak = "")
                return
            }
            if (consentInFlight.compareAndSet(false, true)) {
                val consent = Intent(this, CaptureConsentActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_HISTORY)
                startActivity(consent)
            }
            return
        }
        if (!captureBusy.compareAndSet(false, true)) return

        val gen = generation.get()
        workerHandler.postDelayed({
            if (destroyed.get() || generation.get() != gen) {
                captureBusy.set(false)
                return@postDelayed
            }
            val img = reader.acquireLatestImage()
            if (img == null) {
                captureBusy.set(false)
                return@postDelayed
            }
            var frame: Bitmap? = null
            try {
                frame = imageToBitmap(img)
                val prev = inFlightBitmap.getAndSet(frame)
                if (prev != null && prev !== frame && !prev.isRecycled) prev.recycle()

                val activeFrame = frame
                recognizer.process(InputImage.fromBitmap(activeFrame, 0))
                    .addOnSuccessListener { visionText ->
                        if (destroyed.get() || generation.get() != gen || activeFrame.isRecycled) return@addOnSuccessListener
                        val callout = LiveCoachEngine.evaluateVision(activeFrame, visionText.text)
                        broadcast(callout.hudText, callout.key, armed = true, speak = callout.voiceText)
                    }
                    .addOnFailureListener {
                        if (destroyed.get() || generation.get() != gen || activeFrame.isRecycled) return@addOnFailureListener
                        val callout = LiveCoachEngine.evaluateVision(activeFrame, "")
                        broadcast(callout.hudText, callout.key, armed = true, speak = callout.voiceText)
                    }
                    .addOnCompleteListener {
                        if (inFlightBitmap.compareAndSet(activeFrame, null) && !activeFrame.isRecycled) {
                            activeFrame.recycle()
                        }
                        captureBusy.set(false)
                    }
            } catch (_: Throwable) {
                flushInFlightBitmap()
                frame?.let { if (!it.isRecycled) it.recycle() }
                captureBusy.set(false)
            } finally {
                img.close()
            }
        }, 200L)
    }

    private fun broadcast(status: String, key: String, armed: Boolean, speak: String) {
        if (destroyed.get()) return
        sendBroadcast(
            Intent(ACTION_SCAN_RESULT).apply {
                setPackage(packageName)
                putExtra(EXTRA_STATUS, status)
                putExtra(EXTRA_MOVE_KEY, key)
                putExtra(EXTRA_ARMED, armed)
                putExtra(EXTRA_SPEAK, speak)
            }
        )
    }

    private fun notification(): Notification {
        val id = "alien_vision_capture"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(id, "Alien Vision Capture", NotificationManager.IMPORTANCE_LOW))
        }
        return NotificationCompat.Builder(this, id)
            .setContentTitle("Alien Coach Vision")
            .setContentText("64-square glyph + FEN radar")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        destroyed.set(true)
        consentInFlight.set(false)
        tearDownProjectionSafe()
        runCatching { recognizer.close() }
        workerThread.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val ACTION_INIT_PROJECTION = "com.oruc.aliencoach.INIT_PROJECTION"
        const val ACTION_CAPTURE_NOW = "com.oruc.aliencoach.CAPTURE_NOW"
        const val ACTION_SCAN_RESULT = "com.oruc.aliencoach.SCAN_RESULT"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"
        const val EXTRA_SILENT = "silent"
        const val EXTRA_STATUS = "status"
        const val EXTRA_MOVE_KEY = "move_key"
        const val EXTRA_ARMED = "armed"
        const val EXTRA_SPEAK = "speak"
        const val EXTRA_ALLOW_CONSENT = "allow_consent"

        private val consentInFlight = AtomicBoolean(false)

        fun setConsentInFlight(value: Boolean) {
            consentInFlight.set(value)
        }
    }
}
