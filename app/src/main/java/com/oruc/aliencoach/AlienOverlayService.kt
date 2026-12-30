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
    private lateinit var graderOutput: TextView
    private lateinit var sectorLabel: TextView
    private lateinit var btnAuto: Button
    private lateinit var btnVoice: Button

    private val mainHandler = Handler(Looper.getMainLooper())
    private var moduleIndex = 0
    private var expanded = false
    private var autoScanEnabled = false
    private var captureArmed = false
    private var voiceEnabled = true
    private var ttsReady = false
    private var lastSpokenKey = ""
    private var receiverRegistered = false
    private var tts: TextToSpeech? = null

    private val autoScanRunnable = object : Runnable {
        override fun run() {
            if (!autoScanEnabled) return
            if (captureArmed) {
                triggerScan(allowConsent = false)
            } else {
                coachFromClipboard(silentIfUnchanged = true)
            }
            mainHandler.postDelayed(this, 3000L)
        }
    }

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val msg = intent?.getStringExtra(ScreenCaptureService.EXTRA_STATUS) ?: return
            val key = intent.getStringExtra(ScreenCaptureService.EXTRA_MOVE_KEY) ?: msg
            val armed = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_ARMED, captureArmed) ?: captureArmed
            val silent = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_SILENT, false) ?: false
            mainHandler.post {
                captureArmed = armed
                graderOutput.text = if (autoScanEnabled && !captureArmed) {
                    "$msg\nAUTO: ON (CLIP/lesson fallback active)"
                } else {
                    msg
                }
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
        moduleIndex = OverlayPrefs.loadModule(this)
        initTts()
        registerScanReceiver()
        buildOverlayUi()
    }

    private fun initTts() {
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale.US
                tts?.setPitch(1.15f)
                tts?.setSpeechRate(1.03f)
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
    private fun buildOverlayUi() {
        val overlayType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val pos = OverlayPrefs.loadPos(this)

        val bubbleBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#101722"))
            setStroke(4, Color.parseColor("#00F5A0"))
        }

        bubbleView = TextView(this).apply {
            text = "👽"
            textSize = 24f
            gravity = Gravity.CENTER
            background = bubbleBg
            setPadding(24, 24, 24, 24)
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

        var downX = 0
        var downY = 0
        var startX = 0
        var startY = 0
        var moved = false

        bubbleView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX.toInt()
                    downY = event.rawY.toInt()
                    startX = bubbleParams.x
                    startY = bubbleParams.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX.toInt() - downX
                    val dy = event.rawY.toInt() - downY
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) moved = true
                    bubbleParams.x = (startX + dx).coerceAtLeast(0)
                    bubbleParams.y = (startY + dy).coerceAtLeast(0)
                    windowManager.updateViewLayout(bubbleView, bubbleParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        togglePanel()
                    } else {
                        OverlayPrefs.savePos(this, bubbleParams.x, bubbleParams.y)
                    }
                    true
                }
                else -> false
            }
        }

        panelView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E6101722"))
            setPadding(24, 20, 24, 20)
            visibility = View.GONE
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        sectorLabel = TextView(this).apply {
            setTextColor(Color.parseColor("#00F5A0"))
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnPrev = Button(this).apply {
            text = "<"
            textSize = 12f
            setOnClickListener { cycleSector(-1) }
        }
        val btnNext = Button(this).apply {
            text = ">"
            textSize = 12f
            setOnClickListener { cycleSector(1) }
        }
        val btnHide = Button(this).apply {
            text = "Hide"
            textSize = 11f
            setOnClickListener { togglePanel(forceCollapse = true) }
        }
        headerRow.addView(sectorLabel)
        headerRow.addView(btnPrev)
        headerRow.addView(btnNext)
        headerRow.addView(btnHide)

        graderOutput = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 12, 0, 12)
            text = "Alien coach ready.\nAlien coach: ${AlienTechCoach.lessonForIndex(moduleIndex)}"
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val btnScan = Button(this).apply {
            text = "SCAN"
            textSize = 11f
            setOnClickListener { triggerScan(allowConsent = true) }
        }

        btnAuto = Button(this).apply {
            text = "AUTO: OFF"
            textSize = 11f
            setOnClickListener {
                autoScanEnabled = !autoScanEnabled
                text = if (autoScanEnabled) "AUTO: ON" else "AUTO: OFF"
                mainHandler.removeCallbacks(autoScanRunnable)
                if (autoScanEnabled) mainHandler.post(autoScanRunnable)
            }
        }

        btnVoice = Button(this).apply {
            text = "VOICE: ON"
            textSize = 11f
            setOnClickListener {
                voiceEnabled = !voiceEnabled
                text = if (voiceEnabled) "VOICE: ON" else "VOICE: OFF"
                if (!voiceEnabled) tts?.stop()
            }
        }

        val btnClip = Button(this).apply {
            text = "CLIP"
            textSize = 11f
            setOnClickListener { coachFromClipboard(silentIfUnchanged = false) }
        }

        val btnStop = Button(this).apply {
            text = "Stop"
            textSize = 11f
            setOnClickListener {
                autoScanEnabled = false
                captureArmed = false
                mainHandler.removeCallbacks(autoScanRunnable)
                stopService(Intent(this@AlienOverlayService, ScreenCaptureService::class.java))
                stopSelf()
            }
        }

        actionRow.addView(btnScan)
        actionRow.addView(btnAuto)
        actionRow.addView(btnVoice)
        actionRow.addView(btnClip)
        actionRow.addView(btnStop)

        panelView.addView(headerRow)
        panelView.addView(graderOutput)
        panelView.addView(actionRow)

        val panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
        }

        updateSectorLabel()
        windowManager.addView(bubbleView, bubbleParams)
        windowManager.addView(panelView, panelParams)
    }

    private fun coachFromClipboard(silentIfUnchanged: Boolean) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val raw = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val msg = AlienTechCoach.coachFromScreenText(raw, moduleIndex)
        graderOutput.text = msg
        val key = "CLIP_${AlienTechCoach.fingerprintMoves(raw)}"
        if (voiceEnabled && ttsReady && key != lastSpokenKey && (!silentIfUnchanged || raw.isNotBlank())) {
            lastSpokenKey = key
            val spoken = msg.substringAfter("Alien coach:", msg).trim()
            tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "alien_clip_utterance")
        }
    }

    private fun cycleSector(delta: Int) {
        val total = 5
        moduleIndex = (moduleIndex + delta + total) % total
        OverlayPrefs.saveModule(this, moduleIndex)
        updateSectorLabel()
        val tip = AlienTechCoach.lessonForIndex(moduleIndex)
        graderOutput.text = "Alien coach: $tip"
        if (voiceEnabled && ttsReady) {
            tts?.speak(tip, TextToSpeech.QUEUE_FLUSH, null, "alien_sector_tip")
        }
    }

    private fun updateSectorLabel() {
        sectorLabel.text = "SECTOR ${moduleIndex + 1}/5"
    }

    private fun togglePanel(forceCollapse: Boolean = false) {
        expanded = if (forceCollapse) false else !expanded
        panelView.visibility = if (expanded) View.VISIBLE else View.GONE
    }

    private fun triggerScan(allowConsent: Boolean = true) {
        graderOutput.text = if (allowConsent) "Arming / reading screen..." else "AUTO scanning..."
        val intent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_CAPTURE_NOW
            putExtra(ScreenCaptureService.EXTRA_MODULE_IDX, moduleIndex)
            putExtra(ScreenCaptureService.EXTRA_ALLOW_CONSENT, allowConsent)
        }
        startForegroundService(intent)
    }

    private fun notification(): Notification {
        val channelId = "alien_overlay_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "Alien Coach HUD", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Alien Coach Active")
            .setContentText("Tap 👽 to scan and coach")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        autoScanEnabled = false
        captureArmed = false
        mainHandler.removeCallbacks(autoScanRunnable)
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
