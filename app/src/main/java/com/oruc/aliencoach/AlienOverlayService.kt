package com.oruc.aliencoach

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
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

    private val liveLoop = object : Runnable {
        override fun run() {
            if (!autoEnabled) return
            requestCapture(allowConsent = false)
            mainHandler.postDelayed(this, 2500L)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val status = intent?.getStringExtra(ScreenCaptureService.EXTRA_STATUS) ?: return
            val key = intent.getStringExtra(ScreenCaptureService.EXTRA_MOVE_KEY) ?: status
            val armed = intent.getBooleanExtra(ScreenCaptureService.EXTRA_ARMED, captureArmed)
            val speak = intent.getStringExtra(ScreenCaptureService.EXTRA_SPEAK).orEmpty()
            mainHandler.post {
                captureArmed = armed
                val tag = if (armed) "ARMED" else "UNARMED"
                coachOutput.text = "[$tag] $status"
                speakDeduplicated(key, speak)
            }
        }
    }

    private fun speakDeduplicated(key: String, speak: String) {
        if (!voiceEnabled || !ttsReady || speak.isBlank() || key == lastSpokenKey) return
        lastSpokenKey = key
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "alien_hinglish_tts")
        }
        tts?.speak(speak, TextToSpeech.QUEUE_FLUSH, params, "alien_hinglish_tts")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(1, notification())
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                val hi = Locale.forLanguageTag("hi-IN")
                val res = tts?.setLanguage(hi)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    val enIn = Locale.forLanguageTag("en-IN")
                    val enRes = tts?.setLanguage(enIn)
                    if (enRes == TextToSpeech.LANG_MISSING_DATA || enRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.language = Locale.US
                    }
                }
                tts?.setPitch(1.08f)
                tts?.setSpeechRate(1.12f)
            }
        }
        registerReceiverCompat()
        buildUi()
    }

    private fun registerReceiverCompat() {
        if (receiverRegistered) return
        val filter = IntentFilter(ScreenCaptureService.ACTION_SCAN_RESULT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(receiver, filter)
        }
        receiverRegistered = true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUi() {
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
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
            type,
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
                    if (!moved) {
                        expanded = !expanded
                        panelView.visibility = if (expanded) View.VISIBLE else View.GONE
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
            setBackgroundColor(Color.parseColor("#EB0D131D"))
            setPadding(24, 18, 24, 18)
            visibility = View.GONE
        }

        coachOutput = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 0, 0, 12)
            text = "[UNARMED] SCAN daba bhai, alien coach live hone wala hai."
        }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnScan = Button(this).apply { text = "SCAN"; textSize = 11f; setOnClickListener { requestCapture(true) } }
        btnAuto = Button(this).apply {
            text = "AUTO: OFF"; textSize = 11f
            setOnClickListener {
                autoEnabled = !autoEnabled
                text = if (autoEnabled) "AUTO: ON" else "AUTO: OFF"
                mainHandler.removeCallbacks(liveLoop)
                if (autoEnabled) mainHandler.post(liveLoop)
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
        val btnStop = Button(this).apply {
            text = "STOP"; textSize = 11f
            setOnClickListener {
                autoEnabled = false
                captureArmed = false
                lastSpokenKey = ""
                mainHandler.removeCallbacks(liveLoop)
                tts?.stop()
                stopService(Intent(this@AlienOverlayService, ScreenCaptureService::class.java))
                stopSelf()
            }
        }
        row.addView(btnScan); row.addView(btnAuto); row.addView(btnVoice); row.addView(btnStop)

        panelView.addView(coachOutput)
        panelView.addView(row)

        val panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM }

        windowManager.addView(bubbleView, bubbleParams)
        windowManager.addView(panelView, panelParams)
    }

    private fun requestCapture(allowConsent: Boolean) {
        if (allowConsent && expanded) {
            panelView.visibility = View.GONE
            mainHandler.postDelayed({ if (expanded) panelView.visibility = View.VISIBLE }, 550L)
        }
        startForegroundService(
            Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_CAPTURE_NOW
                putExtra(ScreenCaptureService.EXTRA_ALLOW_CONSENT, allowConsent)
            }
        )
    }

    private fun notification(): Notification {
        val id = "alien_vision_overlay"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(id, "Alien Vision HUD", NotificationManager.IMPORTANCE_LOW))
        }
        return NotificationCompat.Builder(this, id)
            .setContentTitle("Alien Coach Hinglish")
            .setContentText("Live roast & board radar active")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        autoEnabled = false
        captureArmed = false
        lastSpokenKey = ""
        mainHandler.removeCallbacks(liveLoop)
        if (receiverRegistered) {
            runCatching { unregisterReceiver(receiver) }
            receiverRegistered = false
        }
        tts?.stop()
        tts?.shutdown()
        if (::panelView.isInitialized) windowManager.removeViewImmediate(panelView)
        if (::bubbleView.isInitialized) windowManager.removeViewImmediate(bubbleView)
        super.onDestroy()
    }
}
