package com.oruc.aliencoach

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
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
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val workerThread = HandlerThread("AlienCapture").apply { start() }
    private val workerHandler = Handler(workerThread.looper)
    private val captureBusy = AtomicBoolean(false)
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            workerHandler.post {
                tearDownProjection()
                broadcastStatus(
                    "PROJECTION_STOPPED: Funtouch stopped capture — AUTO uses CLIP. Tap SCAN to retry.",
                    "PROJECTION_STOPPED",
                    reason = "PROJECTION_STOPPED",
                    armed = false,
                    silent = true
                )
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(2, notification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_INIT_PROJECTION -> {
                consentInFlight.set(false)
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
                val moduleIdx = intent.getIntExtra(EXTRA_MODULE_IDX, 0)
                val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (code != Activity.RESULT_OK || data == null) {
                    broadcastStatus(
                        "MP_BAD_RESULT: code=$code dataNull=${data == null}",
                        "MP_BAD_RESULT",
                        reason = "MP_BAD_RESULT",
                        armed = false,
                        silent = true
                    )
                    return START_STICKY
                }
                armProjection(code, data, moduleIdx)
            }
            ACTION_CAPTURE_NOW -> captureFrame(
                moduleIdx = intent.getIntExtra(EXTRA_MODULE_IDX, 0),
                allowConsent = intent.getBooleanExtra(EXTRA_ALLOW_CONSENT, false)
            )
        }
        return START_STICKY
    }

    private fun clearStaleScan() {
        runCatching { File(cacheDir, "last_board_scan.png").delete() }
    }

    private fun armProjection(code: Int, data: Intent, moduleIdx: Int) {
        val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        tearDownProjection()
        clearStaleScan()

        val mp = try {
            mgr.getMediaProjection(code, data)
        } catch (se: SecurityException) {
            broadcastStatus(
                "MP_SEC: ${se.message ?: "projection denied"}",
                "MP_SEC",
                reason = "MP_SEC",
                armed = false,
                silent = true
            )
            return
        }

        projection = mp
        if (mp == null) {
            broadcastStatus(
                "MP_NULL: Funtouch returned null projection",
                "MP_NULL",
                reason = "MP_NULL",
                armed = false,
                silent = true
            )
            return
        }

        mp.registerCallback(projectionCallback, workerHandler)
        try {
            setupReader()
        } catch (t: Throwable) {
            tearDownProjection()
            broadcastStatus(
                "VD_ERR: ${t.message ?: "virtual display failed"}",
                "VD_ERR",
                reason = "VD_ERR",
                armed = false,
                silent = true
            )
            return
        }

        broadcastStatus(
            "Capture ARMED — reading Chess.com board.",
            "MP_ARMED",
            reason = "MP_ARMED",
            armed = true,
            silent = true
        )
        workerHandler.postDelayed({ captureFrame(moduleIdx, allowConsent = false) }, 650L)
    }

    private fun cropBoardAndStrip(raw: Bitmap, w: Int, h: Int): Bitmap {
        val cropH = (h * 0.72f).toInt().coerceIn(1, h)
        val cropped = Bitmap.createBitmap(raw, 0, 0, w, cropH)
        raw.recycle()
        return cropped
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
            "AlienBoardScan",
            w,
            h,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            workerHandler
        )
    }

    private fun tearDownProjection() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        projection?.unregisterCallback(projectionCallback)
        projection?.stop()
        projection = null
        captureBusy.set(false)
    }

    private fun captureFrame(moduleIdx: Int, allowConsent: Boolean) {
        if (consentInFlight.get()) return

        val reader = imageReader
        if (projection == null || reader == null) {
            if (!allowConsent) {
                broadcastStatus(
                    "NO_TOKEN: tap SCAN once to arm (AUTO stays ON with CLIP).",
                    "UNARMED",
                    reason = "NO_TOKEN",
                    armed = false,
                    silent = true
                )
                return
            }
            if (consentInFlight.compareAndSet(false, true)) {
                broadcastStatus(
                    "CONSENT_PROMPT: approve screen capture once.",
                    "CONSENT_PROMPT",
                    reason = "CONSENT_PROMPT",
                    armed = false,
                    silent = true
                )
                val consent = Intent(this, CaptureConsentActivity::class.java)
                    .putExtra(EXTRA_MODULE_IDX, moduleIdx)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_NO_HISTORY
                    )
                startActivity(consent)
            }
            return
        }

        if (!captureBusy.compareAndSet(false, true)) return

        workerHandler.postDelayed({
            val img = reader.acquireLatestImage()
            if (img == null) {
                captureBusy.set(false)
                broadcastStatus(
                    "Waiting for frame... keep board visible.",
                    "NO_FRAME",
                    reason = "NO_FRAME",
                    armed = true,
                    silent = true
                )
                return@postDelayed
            }
            try {
                val plane = img.planes[0]
                val rowStride = plane.rowStride
                val pixelStride = plane.pixelStride
                val w = img.width
                val h = img.height
                val raw = Bitmap.createBitmap(rowStride / pixelStride, h, Bitmap.Config.ARGB_8888)
                raw.copyPixelsFromBuffer(plane.buffer)
                val full = Bitmap.createBitmap(raw, 0, 0, w, h)
                raw.recycle()
                val cropped = cropBoardAndStrip(full, w, h)

                val outFile = File(cacheDir, "last_board_scan.png")
                FileOutputStream(outFile).use { cropped.compress(Bitmap.CompressFormat.PNG, 85, it) }
                cropped.recycle()

                runOcr(outFile, moduleIdx)
            } catch (_: Throwable) {
                captureBusy.set(false)
                broadcastStatus(
                    "CAPTURE_ERR: frame read failed.",
                    "CAPTURE_ERR",
                    reason = "CAPTURE_ERR",
                    armed = projection != null,
                    silent = true
                )
            } finally {
                img.close()
            }
        }, 250L)
    }

    private fun runOcr(file: File, moduleIdx: Int) {
        val bmp = BitmapFactory.decodeFile(file.absolutePath)
        if (bmp == null) {
            captureBusy.set(false)
            broadcastStatus(
                "DECODE_ERR: capture decode failed.",
                "DECODE_ERR",
                reason = "DECODE_ERR",
                armed = true,
                silent = true
            )
            return
        }
        val image = InputImage.fromBitmap(bmp, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val raw = visionText.text
                val lower = raw.lowercase()
                if (lower.contains("start recording or casting") || lower.contains("passwords, payment details")) {
                    broadcastStatus(
                        "DIALOG_FRAME: switch to your chess app.",
                        "DIALOG_FRAME",
                        reason = "DIALOG_FRAME",
                        armed = true,
                        silent = true
                    )
                    return@addOnSuccessListener
                }
                val msg = AlienTechCoach.coachFromScreenText(raw, moduleIdx)
                val key = AlienTechCoach.fingerprintMoves(raw)
                broadcastStatus(msg, key, reason = "OK", armed = true, silent = false)
            }
            .addOnFailureListener { err ->
                val fallback = AlienMagnusEngine.analyzeMoves(emptyList(), moduleIdx).spokenLine
                broadcastStatus(
                    "OCR_ERR: ${err.message ?: "offline"} — $fallback",
                    "ERR_$moduleIdx",
                    reason = "OCR_ERR",
                    armed = true,
                    silent = true
                )
            }
            .addOnCompleteListener {
                bmp.recycle()
                captureBusy.set(false)
            }
    }

    private fun broadcastStatus(
        msg: String,
        moveKey: String,
        reason: String,
        armed: Boolean,
        silent: Boolean
    ) {
        val i = Intent(ACTION_SCAN_RESULT).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATUS, msg)
            putExtra(EXTRA_MOVE_KEY, moveKey)
            putExtra(EXTRA_REASON, reason)
            putExtra(EXTRA_ARMED, armed)
            putExtra(EXTRA_SILENT, silent)
        }
        sendBroadcast(i)
    }

    private fun notification(): Notification {
        val id = "alien_capture_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(id, "Alien Screen Scan", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return NotificationCompat.Builder(this, id)
            .setContentTitle("Alien Coach Ready")
            .setContentText("Offline local session stays armed across scans")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        consentInFlight.set(false)
        tearDownProjection()
        recognizer.close()
        workerThread.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val ACTION_INIT_PROJECTION = "com.oruc.aliencoach.INIT_PROJECTION"
        const val ACTION_CAPTURE_NOW = "com.oruc.aliencoach.CAPTURE_NOW"
        const val ACTION_SCAN_RESULT = "com.oruc.aliencoach.SCAN_RESULT"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"
        const val EXTRA_STATUS = "status"
        const val EXTRA_MOVE_KEY = "move_key"
        const val EXTRA_REASON = "reason"
        const val EXTRA_MODULE_IDX = "module_idx"
        const val EXTRA_ALLOW_CONSENT = "allow_consent"
        const val EXTRA_ARMED = "armed"
        const val EXTRA_SILENT = "silent"

        private val consentInFlight = AtomicBoolean(false)

        fun setConsentInFlight(value: Boolean) {
            consentInFlight.set(value)
        }
    }
}
