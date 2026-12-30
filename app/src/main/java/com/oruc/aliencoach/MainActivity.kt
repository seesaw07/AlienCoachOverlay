package com.oruc.aliencoach

import android.os.Bundle
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val game = ChessGame()
    private lateinit var boardView: ChessBoardView
    private lateinit var txtCoach: TextView
    private lateinit var txtEval: TextView
    private lateinit var evalBar: ProgressBar
    private lateinit var engine: StockfishEngine
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        engine = StockfishEngine(this)
        boardView = findViewById(R.id.boardView)
        txtCoach = findViewById(R.id.txtCoach)
        txtEval = findViewById(R.id.txtEval)
        evalBar = findViewById(R.id.evalBar)

        boardView.game = game
        boardView.onMovePlayed = { from, to ->
            val turn = if (game.whiteToMove) "White" else "Black"
            txtCoach.text = "Played ${from.uci()}->${to.uci()}. Auto-detected: $turn to move. Tap HINT for Stockfish analysis."
        }

        findViewById<Button>(R.id.btnHint).setOnClickListener { runHint() }
        findViewById<Button>(R.id.btnFlip).setOnClickListener {
            boardView.flipped = !boardView.flipped
            boardView.invalidate()
        }
        findViewById<Button>(R.id.btnUndo).setOnClickListener {
            if (game.undo()) {
                boardView.hintFrom = null
                boardView.hintTo = null
                boardView.invalidate()
                txtCoach.text = "Move undone. Tap HINT to analyze again."
            }
        }
        findViewById<Button>(R.id.btnNew).setOnClickListener {
            game.reset()
            boardView.hintFrom = null
            boardView.hintTo = null
            boardView.invalidate()
            evalBar.progress = 500
            txtEval.text = "+0.0"
            txtCoach.text = "New game started. White to move. Tap HINT for opening advice."
        }
    }

    private fun runHint() {
        val fen = game.toFen()
        txtCoach.text = "Stockfish analyzing..."
        executor.execute {
            val res = engine.analyze(fen, depth = 12)
            val text = AlienCoachExplainer.explain(game, res)
            runOnUiThread {
                txtCoach.text = text
                if (res.error == null && res.bestMoveUci.length >= 4) {
                    val fc = res.bestMoveUci[0] - 'a'
                    val fr = 8 - (res.bestMoveUci[1] - '0')
                    val tc = res.bestMoveUci[2] - 'a'
                    val tr = 8 - (res.bestMoveUci[3] - '0')
                    if (fr in 0..7 && fc in 0..7 && tr in 0..7 && tc in 0..7) {
                        boardView.hintFrom = Square(fr, fc)
                        boardView.hintTo = Square(tr, tc)
                        boardView.invalidate()
                    }
                    val whiteCp = if (game.whiteToMove) res.scoreCp else -res.scoreCp
                    val clamped = whiteCp.coerceIn(-1000, 1000)
                    evalBar.progress = 500 + (clamped / 2)
                    txtEval.text = if (res.isMate) "M${res.mateIn}" else {
                        val p = whiteCp / 100f
                        if (p >= 0f) "+%.1f".format(p) else "%.1f".format(p)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
