package com.oruc.aliencoach

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

class AlienOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: OverlayPrefs
    private lateinit var rootContainer: LinearLayout
    private lateinit var bubbleView: TextView
    private lateinit var panelView: LinearLayout
    private lateinit var sectorTitle: TextView
    private lateinit var checklistBody: TextView
    private lateinit var alienRuleBody: TextView
    private lateinit var graderOutput: TextView
    private lateinit var moveInput: EditText
    private lateinit var fenInput: EditText

    private lateinit var params: WindowManager.LayoutParams
    private val mainHandler = Handler(Looper.getMainLooper())
    private var moduleIndex = 0
    private var isExpanded = false
    private var isAttached = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = OverlayPrefs(this)
        moduleIndex = prefs.lastModuleIndex.coerceIn(0, AlienCurriculum.modules.lastIndex)
        startForeground(1, buildNotification())
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        buildOverlayUi()
    }

    private fun buildNotification(): Notification {
        val channelId = "alien_coach_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Alien Coach Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("Alien Coach v2 Active")
            .setContentText("Floating HUD ready over Chess.com / Lichess")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
    }

    private fun buildOverlayUi() {
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.bubbleX
            y = prefs.bubbleY
        }

        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        bubbleView = TextView(this).apply {
            text = "👽"
            textSize = 24f
            gravity = Gravity.CENTER
            setPadding(24, 18, 24, 18)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E60B1020"))
                setStroke(3, Color.parseColor("#00F5A0"))
            }
        }

        panelView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(28, 24, 28, 24)
            background = GradientDrawable().apply {
                cornerRadius = 24f
                setColor(Color.parseColor("#F50B1020"))
                setStroke(2, Color.parseColor("#00F5A0"))
            }
        }

        sectorTitle = TextView(this).apply {
            setTextColor(Color.parseColor("#00F5A0"))
            textSize = 15f
            paint.isFakeBoldText = true
        }

        checklistBody = TextView(this).apply {
            setTextColor(Color.parseColor("#E8EEF8"))
            textSize = 13f
            setPadding(0, 10, 0, 8)
        }

        alienRuleBody = TextView(this).apply {
            setTextColor(Color.parseColor("#9DB2CE"))
            textSize = 12f
            setPadding(0, 0, 0, 10)
        }

        moveInput = EditText(this).apply {
            hint = "Move SAN (e.g. Nf6, g6)"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7D91AD"))
            textSize = 12f
        }

        fenInput = EditText(this).apply {
            hint = "Optional FEN for scan"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7D91AD"))
            textSize = 11f
        }

        graderOutput = TextView(this).apply {
            text = "Grader ready: enter a move or FEN."
            setTextColor(Color.parseColor("#00F5A0"))
            textSize = 11f
            setPadding(0, 6, 0, 8)
        }

        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnGrade = Button(this).apply {
            text = "Grade"
            textSize = 11f
            setOnClickListener {
                val res = AlienCoachEngine.gradeBeginnerMove(moveInput.text.toString(), fenInput.text.toString())
                graderOutput.text = res
            }
        }
        val btnCloud = Button(this).apply {
            text = "SF Eval"
            textSize = 11f
            setOnClickListener {
                val fen = fenInput.text.toString().ifBlank {
                    "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
                }
                graderOutput.text = "Querying Lichess cloud eval..."
                AlienCoachEngine.fetchLichessCloudEval(fen) { msg ->
                    mainHandler.post { graderOutput.text = msg }
                }
            }
        }
        actionRow.addView(btnGrade)
        actionRow.addView(btnCloud)

        val navRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnPrev = Button(this).apply {
            text = "<"
            textSize = 11f
            setOnClickListener {
                moduleIndex = if (moduleIndex - 1 < 0) AlienCurriculum.modules.lastIndex else moduleIndex - 1
                prefs.lastModuleIndex = moduleIndex
                renderModule()
            }
        }
        val btnNext = Button(this).apply {
            text = ">"
            textSize = 11f
            setOnClickListener {
                moduleIndex = (moduleIndex + 1) % AlienCurriculum.modules.size
                prefs.lastModuleIndex = moduleIndex
                renderModule()
            }
        }
        val btnHide = Button(this).apply {
            text = "Hide"
            textSize = 11f
            setOnClickListener { setExpanded(false) }
        }
        navRow.addView(btnPrev)
        navRow.addView(btnNext)
        navRow.addView(btnHide)

        panelView.addView(sectorTitle)
        panelView.addView(checklistBody)
        panelView.addView(alienRuleBody)
        panelView.addView(moveInput)
        panelView.addView(fenInput)
        panelView.addView(actionRow)
        panelView.addView(graderOutput)
        panelView.addView(navRow)

        rootContainer.addView(bubbleView)
        rootContainer.addView(panelView)

        attachDragAndClick(bubbleView)
        renderModule()

        windowManager.addView(rootContainer, params)
        isAttached = true
    }

    private fun setExpanded(expanded: Boolean) {
        isExpanded = expanded
        panelView.visibility = if (expanded) View.VISIBLE else View.GONE
        params.flags = if (expanded) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (isAttached) {
            windowManager.updateViewLayout(rootContainer, params)
        }
    }

    private fun renderModule() {
        val mod = AlienCurriculum.modules[moduleIndex]
        sectorTitle.text = "${mod.sector} — ${mod.title}"
        checklistBody.text = mod.checklist.joinToString("\n")
        alienRuleBody.text = "RULE: ${mod.alienRule}"
    }

    private fun attachDragAndClick(view: View) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) {
                        moved = true
                        val metrics = resources.displayMetrics
                        params.x = (initialX + dx).coerceIn(0, (metrics.widthPixels - 120).coerceAtLeast(0))
                        params.y = (initialY + dy).coerceIn(0, (metrics.heightPixels - 160).coerceAtLeast(0))
                        windowManager.updateViewLayout(rootContainer, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        setExpanded(!isExpanded)
                    } else {
                        prefs.bubbleX = params.x
                        prefs.bubbleY = params.y
                    }
                    true
                }
                else -> false
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isAttached) {
            windowManager.removeView(rootContainer)
            isAttached = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }
}
