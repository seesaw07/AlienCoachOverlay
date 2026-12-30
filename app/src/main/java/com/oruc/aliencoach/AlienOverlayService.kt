package com.oruc.aliencoach

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.Locale

class AlienOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var bubbleView: TextView
    private lateinit var panelView: LinearLayout
    private lateinit var coachOutput: TextView
    private lateinit var btnAuto: Button
    private lateinit var btnVoice: Button

    private val mainHandler = Handler(Looper.getMainLooper())
    private var expanded = false
    private var autoEnabled = false
    private var captureArmed = false
    private var voiceEnabled = true
    private var ttsReady = false
    private var lastSpokenKey = ""
    private var receiverRegistered = false
    private var tts: TextToSpeech? = null

    private val autoRunnable = object : Runnable {
        override fun run() {
            if (!autoEnabled) return
            if (captureArmed) {
                triggerScan(allowConsent = false)
            } else {
                coachFromClipboard(silentIfUnchanged = true)
            }
            mainHandler.postDelayed(this, 3500L)
        }
    }

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val msg = intent?.getStringExtra(ScreenCaptureService.EXTRA_STATUS) ?: return
            val key = intent.getStringExtra(ScreenCaptureService.EXTRA_MOVE_KEY) ?: msg
            val reason = intent.getStringExtra(ScreenCaptureService.EXTRA_REASON).orEmpty()
            val armed = intent.getBooleanExtra(ScreenCaptureService.EXTRA_ARMED, captureArmed)
            val silent = intent.getBooleanExtra(ScreenCaptureService.EXTRA_SILENT, false)
            mainHandler.post {
                captureArmed = armed
                val armTag = if (armed) "ARMED" else "UNARMED"
                val reasonTag = if (reason.isNotBlank() && reason != "OK") "[$reason] " else ""
                val fallbackHint = if (!armed && autoEnabled) " | AUTO using CLIP" else ""
                coachOutput.text = "[$armTag] $reasonTag$msg$fallbackHint"
                if (voiceEnabled && ttsReady && !silent && key != lastSpokenKey) {
                    lastSpokenKey = key
                    val spoken = msg.substringAfter("Alien coach:", msg).trim()
                    tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "alien_coach_utterance")
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(1, notification())
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        initTts()
        registerScanReceiver()
        buildUi()
    }

    private fun initTts() {
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale.US
                tts?.setPitch(1.1f)
                tts?.setSpeechRate(1.04f)
            }
        }
    }

    private fun registerScanReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(ScreenCaptureService.ACTION_SCAN_RESULT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(scanReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(scanReceiver, filter)
        }
        receiverRegistered = true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUi() {
        val overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val pos = OverlayPrefs.loadPos(this)

        bubbleView = TextView(this).apply {
            text = "👽"
            textSize = 24f
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#101722"))
                setStroke(4, Color.parseColor("#00F5A0"))
            }
        }

        val bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = pos.first
            y = pos.second
        }

        var downX = 0; var downY = 0; var startX = 0; var startY = 0; var moved = false
        bubbleView.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX.toInt(); downY = e.rawY.toInt()
                    startX = bubbleParams.x; startY = bubbleParams.y; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX.toInt() - downX; val dy = e.rawY.toInt() - downY
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) moved = true
                    bubbleParams.x = (startX + dx).coerceAtLeast(0)
                    bubbleParams.y = (startY + dy).coerceAtLeast(0)
                    windowManager.updateViewLayout(bubbleView, bubbleParams); true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel() else OverlayPrefs.savePos(this, bubbleParams.x, bubbleParams.y)
                    true
                }
                else -> false
            }
        }

        panelView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#EB0D131D"))
            setPadding(24, 18, 24, 18)
            visibility = View.GONE
        }

        coachOutput = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 0, 0, 12)
            text = "[UNARMED] Free offline Alien Coach ready. Tap SCAN to arm or CLIP for moves."
        }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnScan = Button(this).apply { text = "SCAN"; textSize = 11f; setOnClickListener { triggerScan(true) } }
        btnAuto = Button(this).apply {
            text = "AUTO: OFF"; textSize = 11f
            setOnClickListener {
                autoEnabled = !autoEnabled
                text = if (autoEnabled) "AUTO: ON" else "AUTO: OFF"
                mainHandler.removeCallbacks(autoRunnable)
                if (autoEnabled) mainHandler.post(autoRunnable)
            }
        }
        btnVoice = Button(this).apply {
            text = "VOICE: ON"; textSize = 11f
            setOnClickListener {
                voiceEnabled = !voiceEnabled
                text = if (voiceEnabled) "VOICE: ON" else "VOICE: OFF"
                if (!voiceEnabled) tts?.stop()
            }
        }
        val btnClip = Button(this).apply { text = "CLIP"; textSize = 11f; setOnClickListener { coachFromClipboard(false) } }
        val btnStop = Button(this).apply {
            text = "STOP"; textSize = 11f
            setOnClickListener {
                autoEnabled = false
                captureArmed = false
                mainHandler.removeCallbacks(autoRunnable)
                stopService(Intent(this@AlienOverlayService, ScreenCaptureService::class.java))
                stopSelf()
            }
        }
        row.addView(btnScan); row.addView(btnAuto); row.addView(btnVoice); row.addView(btnClip); row.addView(btnStop)

        panelView.addView(coachOutput)
        panelView.addView(row)

        val panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM }

        windowManager.addView(bubbleView, bubbleParams)
        windowManager.addView(panelView, panelParams)
    }

    private fun coachFromClipboard(silentIfUnchanged: Boolean) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val raw = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (silentIfUnchanged && raw.isBlank()) return
        val msg = AlienTechCoach.coachFromScreenText(raw, 0)
        val key = "CLIP_${AlienTechCoach.fingerprintMoves(raw)}"
        val armTag = if (captureArmed) "ARMED" else "UNARMED"
        coachOutput.text = "[$armTag] $msg"
        if (voiceEnabled && ttsReady && (!silentIfUnchanged || key != lastSpokenKey)) {
            lastSpokenKey = key
            val spoken = msg.substringAfter("Alien coach:", msg).trim()
            tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "alien_clip_utterance")
        }
    }

    private fun togglePanel() {
        expanded = !expanded
        panelView.visibility = if (expanded) View.VISIBLE else View.GONE
    }

    private fun triggerScan(allowConsent: Boolean) {
        val restore = expanded
        if (allowConsent && restore) {
            panelView.visibility = View.GONE
            mainHandler.postDelayed({ if (expanded) panelView.visibility = View.VISIBLE }, 550L)
        }
        val armTag = if (captureArmed) "ARMED" else "UNARMED"
        coachOutput.text = if (allowConsent) "[$armTag] Arming board scan..." else "[$armTag] Scanning board..."
        val intent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_CAPTURE_NOW
            putExtra(ScreenCaptureService.EXTRA_MODULE_IDX, 0)
            putExtra(ScreenCaptureService.EXTRA_ALLOW_CONSENT, allowConsent)
        }
        startForegroundService(intent)
    }

    private fun notification(): Notification {
        val id = "alien_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(id, "Alien Coach HUD", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return NotificationCompat.Builder(this, id)
            .setContentTitle("Alien Coach Active")
            .setContentText("Free offline coaching HUD")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        autoEnabled = false
        captureArmed = false
        mainHandler.removeCallbacks(autoRunnable)
        if (receiverRegistered) {
            unregisterReceiver(scanReceiver)
            receiverRegistered = false
        }
        tts?.stop()
        tts?.shutdown()
        if (::panelView.isInitialized) windowManager.removeViewImmediate(panelView)
        if (::bubbleView.isInitialized) windowManager.removeViewImmediate(bubbleView)
        super.onDestroy()
    }
}
