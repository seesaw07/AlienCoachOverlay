package com.oruc.aliencoach

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

class ChessBoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var game: ChessGame = ChessGame()
    var flipped: Boolean = false
    var hintFrom: Square? = null
    var hintTo: Square? = null
    var onMovePlayed: ((Square, Square) -> Unit)? = null

    private var selected: Square? = null
    private var legalTargets: List<Square> = emptyList()

    private val lightPaint = Paint().apply { color = Color.parseColor("#E6DEC8") }
    private val darkPaint = Paint().apply { color = Color.parseColor("#5B8C5A") }
    private val selPaint = Paint().apply { color = Color.parseColor("#AAFFD166") }
    private val hintPaint = Paint().apply { color = Color.parseColor("#9900F5A0") }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#880D131D") }
    private val piecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.BLACK
    }

    private val unicodePieces = mapOf(
        'K' to "♔", 'Q' to "♕", 'R' to "♖", 'B' to "♗", 'N' to "♘", 'P' to "♙",
        'k' to "♚", 'q' to "♛", 'r' to "♜", 'b' to "♝", 'n' to "♞", 'p' to "♟"
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val boardSize = min(width, height).toFloat()
        val sqSize = boardSize / 8f
        val offsetX = (width - boardSize) / 2f
        val offsetY = (height - boardSize) / 2f

        piecePaint.textSize = sqSize * 0.72f

        for (vr in 0 until 8) {
            for (vc in 0 until 8) {
                val r = if (flipped) 7 - vr else vr
                val c = if (flipped) 7 - vc else vc
                val x = offsetX + vc * sqSize
                val y = offsetY + vr * sqSize
                canvas.drawRect(x, y, x + sqSize, y + sqSize, if ((r + c) % 2 == 0) lightPaint else darkPaint)

                if (selected == Square(r, c)) {
                    canvas.drawRect(x, y, x + sqSize, y + sqSize, selPaint)
                }
                if (hintFrom == Square(r, c) || hintTo == Square(r, c)) {
                    canvas.drawRect(x, y, x + sqSize, y + sqSize, hintPaint)
                }
                if (legalTargets.contains(Square(r, c))) {
                    canvas.drawCircle(x + sqSize / 2f, y + sqSize / 2f, sqSize * 0.16f, dotPaint)
                }

                val p = game.pieceAt(r, c)
                if (p != '.') {
                    val glyph = unicodePieces[p] ?: p.toString()
                    piecePaint.color = if (p.isUpperCase()) Color.parseColor("#FFFFFF") else Color.parseColor("#111111")
                    val textY = y + sqSize / 2f - (piecePaint.descent() + piecePaint.ascent()) / 2f
                    canvas.drawText(glyph, x + sqSize / 2f, textY, piecePaint)
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true
        val boardSize = min(width, height).toFloat()
        val sqSize = boardSize / 8f
        val offsetX = (width - boardSize) / 2f
        val offsetY = (height - boardSize) / 2f

        val vc = ((event.x - offsetX) / sqSize).toInt()
        val vr = ((event.y - offsetY) / sqSize).toInt()
        if (vr !in 0..7 || vc !in 0..7) return true

        val tapped = Square(if (flipped) 7 - vr else vr, if (flipped) 7 - vc else vc)
        val curSel = selected

        if (curSel != null && legalTargets.contains(tapped)) {
            if (game.tryMove(curSel, tapped)) {
                selected = null
                legalTargets = emptyList()
                hintFrom = null
                hintTo = null
                invalidate()
                onMovePlayed?.invoke(curSel, tapped)
                return true
            }
        }

        val p = game.pieceAt(tapped.row, tapped.col)
        if (p != '.' && p.isUpperCase() == game.whiteToMove) {
            selected = tapped
            legalTargets = game.legalTargetsFrom(tapped)
        } else {
            selected = null
            legalTargets = emptyList()
        }
        invalidate()
        return true
    }
}
