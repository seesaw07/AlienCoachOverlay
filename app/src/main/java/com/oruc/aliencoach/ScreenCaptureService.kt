package com.oruc.aliencoach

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

class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val workerThread = HandlerThread("AlienCapture").apply { start() }
    private val workerHandler = Handler(workerThread.looper)
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(2, notification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_INIT_PROJECTION -> {
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
                val moduleIdx = intent.getIntExtra(EXTRA_MODULE_IDX, 0)
                val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (code != -1 && data != null) {
                    val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    projection?.stop()
                    projection = mgr.getMediaProjection(code, data)
                    setupReader()
                    captureFrame(moduleIdx)
                }
            }
            ACTION_CAPTURE_NOW -> captureFrame(intent.getIntExtra(EXTRA_MODULE_IDX, 0))
        }
        return START_STICKY
    }

    private fun setupReader() {
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        virtualDisplay?.release()
        imageReader?.close()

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

    private fun captureFrame(moduleIdx: Int) {
        val reader = imageReader
        if (projection == null || reader == null) {
            broadcastStatus("Grant screen capture once, then tap SCAN again.", "NO_PROJECTION")
            val consent = Intent(this, CaptureConsentActivity::class.java)
                .putExtra(EXTRA_MODULE_IDX, moduleIdx)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(consent)
            return
        }

        workerHandler.postDelayed({
            val img = reader.acquireLatestImage()
            if (img == null) {
                broadcastStatus("No fresh frame yet — wait 1s and tap SCAN.", "NO_FRAME")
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
                val cropped = Bitmap.createBitmap(raw, 0, 0, w, h)
                raw.recycle()

                val outFile = File(cacheDir, "last_board_scan.png")
                FileOutputStream(outFile).use { cropped.compress(Bitmap.CompressFormat.PNG, 85, it) }
                cropped.recycle()

                runOcr(outFile, moduleIdx)
            } finally {
                img.close()
            }
        }, 160)
    }

    private fun runOcr(file: File, moduleIdx: Int) {
        val bmp = BitmapFactory.decodeFile(file.absolutePath)
        if (bmp == null) {
            broadcastStatus("Capture decode failed.", "DECODE_ERR")
            return
        }
        val image = InputImage.fromBitmap(bmp, 0)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val raw = visionText.text
                val msg = AlienTechCoach.coachFromScreenText(raw, moduleIdx)
                val key = AlienTechCoach.fingerprintMoves(raw).ifEmpty { "EMPTY_${raw.hashCode()}" }
                broadcastStatus(msg, key)
            }
            .addOnFailureListener { err ->
                val fallback = AlienTechCoach.lessonForIndex(moduleIdx)
                broadcastStatus("OCR error: ${err.message ?: "failed"}\nAlien coach: $fallback", "ERR_$moduleIdx")
            }
            .addOnCompleteListener {
                bmp.recycle()
            }
    }

    private fun broadcastStatus(msg: String, moveKey: String) {
        val i = Intent(ACTION_SCAN_RESULT).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATUS, msg)
            putExtra(EXTRA_MOVE_KEY, moveKey)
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
            .setContentText("Tap SCAN to read screen & teach")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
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
        const val EXTRA_MODULE_IDX = "module_idx"
    }
}
