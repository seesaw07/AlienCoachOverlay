package com.oruc.aliencoach

import kotlin.math.abs

data class Square(val row: Int, val col: Int) {
    fun uci(): String = "${'a' + col}${8 - row}"
}

data class ChessMove(
    val from: Square,
    val to: Square,
    val promotion: Char? = null
) {
    fun uci(): String = from.uci() + to.uci() + (promotion?.lowercaseChar()?.toString() ?: "")
}

class ChessGame {
    val board: Array<CharArray> = Array(8) { CharArray(8) { '.' } }
    var whiteToMove: Boolean = true
        private set
    private val history = ArrayDeque<String>()

    init {
        reset()
    }

    fun reset() {
        history.clear()
        loadFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1")
    }

    fun loadFen(fen: String) {
        val parts = fen.trim().split(Regex("\\s+"))
        val ranks = parts[0].split("/")
        for (r in 0 until 8) {
            var c = 0
            for (ch in ranks[r]) {
                if (ch.isDigit()) {
                    repeat(ch.digitToInt()) {
                        board[r][c] = '.'
                        c++
                    }
                } else {
                    board[r][c] = ch
                    c++
                }
            }
        }
        whiteToMove = parts.getOrNull(1) != "b"
    }

    fun toFen(): String {
        val sb = StringBuilder()
        for (r in 0 until 8) {
            var empty = 0
            for (c in 0 until 8) {
                val p = board[r][c]
                if (p == '.') empty++ else {
                    if (empty > 0) { sb.append(empty); empty = 0 }
                    sb.append(p)
                }
            }
            if (empty > 0) sb.append(empty)
            if (r < 7) sb.append('/')
        }
        sb.append(if (whiteToMove) " w - - 0 1" else " b - - 0 1")
        return sb.toString()
    }

    fun undo(): Boolean {
        val prev = history.removeLastOrNull() ?: return false
        loadFen(prev)
        return true
    }

    fun pieceAt(r: Int, c: Int): Char = board[r][c]

    fun legalTargetsFrom(from: Square): List<Square> {
        val p = board[from.row][from.col]
        if (p == '.' || p.isUpperCase() != whiteToMove) return emptyList()
        return generatePseudoMovesFrom(from).filter { isLegalMove(it) }.map { it.to }
    }

    fun tryMove(from: Square, to: Square): Boolean {
        val p = board[from.row][from.col]
        if (p == '.' || p.isUpperCase() != whiteToMove) return false
        val promo = if (p.lowercaseChar() == 'p' && (to.row == 0 || to.row == 7)) {
            if (whiteToMove) 'Q' else 'q'
        } else null
        val move = ChessMove(from, to, promo)
        val legal = generatePseudoMovesFrom(from).any { it.to == to && isLegalMove(move) }
        if (!legal) return false

        history.addLast(toFen())
        applyRaw(move)
        whiteToMove = !whiteToMove
        return true
    }

    private fun isLegalMove(m: ChessMove): Boolean {
        val snapshot = toFen()
        applyRaw(m)
        val inCheck = isKingInCheck(whiteToMove)
        loadFen(snapshot)
        return !inCheck
    }

    private fun applyRaw(m: ChessMove) {
        val moving = board[m.from.row][m.from.col]
        board[m.from.row][m.from.col] = '.'
        board[m.to.row][m.to.col] = m.promotion ?: moving
    }

    fun isKingInCheck(whiteKing: Boolean): Boolean {
        val kingChar = if (whiteKing) 'K' else 'k'
        var kr = -1; var kc = -1
        for (r in 0 until 8) for (c in 0 until 8) {
            if (board[r][c] == kingChar) { kr = r; kc = c }
        }
        if (kr == -1) return false
        val attackerWhite = !whiteKing
        for (r in 0 until 8) for (c in 0 until 8) {
            val p = board[r][c]
            if (p != '.' && p.isUpperCase() == attackerWhite) {
                if (attacks(Square(r, c), Square(kr, kc), p)) return true
            }
        }
        return false
    }

    private fun attacks(from: Square, to: Square, piece: Char): Boolean {
        val dr = to.row - from.row
        val dc = to.col - from.col
        return when (piece.lowercaseChar()) {
            'p' -> {
                val dir = if (piece.isUpperCase()) -1 else 1
                dr == dir && abs(dc) == 1
            }
            'n' -> abs(dr) * abs(dc) == 2
            'b' -> abs(dr) == abs(dc) && dr != 0 && pathClear(from, to)
            'r' -> (dr == 0 || dc == 0) && (dr != 0 || dc != 0) && pathClear(from, to)
            'q' -> (abs(dr) == abs(dc) || dr == 0 || dc == 0) && (dr != 0 || dc != 0) && pathClear(from, to)
            'k' -> abs(dr) <= 1 && abs(dc) <= 1 && (dr != 0 || dc != 0)
            else -> false
        }
    }

    private fun pathClear(from: Square, to: Square): Boolean {
        val sr = Integer.signum(to.row - from.row)
        val sc = Integer.signum(to.col - from.col)
        var r = from.row + sr
        var c = from.col + sc
        while (r != to.row || c != to.col) {
            if (board[r][c] != '.') return false
            r += sr; c += sc
        }
        return true
    }

    private fun generatePseudoMovesFrom(from: Square): List<ChessMove> {
        val out = mutableListOf<ChessMove>()
        val p = board[from.row][from.col]
        if (p == '.') return out
        val white = p.isUpperCase()
        when (p.lowercaseChar()) {
            'p' -> {
                val dir = if (white) -1 else 1
                val startRow = if (white) 6 else 1
                val nr = from.row + dir
                if (nr in 0..7 && board[nr][from.col] == '.') {
                    out.add(ChessMove(from, Square(nr, from.col)))
                    val nr2 = from.row + dir * 2
                    if (from.row == startRow && board[nr2][from.col] == '.') {
                        out.add(ChessMove(from, Square(nr2, from.col)))
                    }
                }
                for (dc in listOf(-1, 1)) {
                    val nc = from.col + dc
                    if (nr in 0..7 && nc in 0..7) {
                        val t = board[nr][nc]
                        if (t != '.' && t.isUpperCase() != white) {
                            out.add(ChessMove(from, Square(nr, nc)))
                        }
                    }
                }
            }
            'n' -> {
                val jumps = listOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
                for ((dr, dc) in jumps) addStep(from, dr, dc, white, out)
            }
            'b' -> addRays(from, listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1), white, out)
            'r' -> addRays(from, listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1), white, out)
            'q' -> addRays(from, listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1), white, out)
            'k' -> for (dr in -1..1) for (dc in -1..1) if (dr != 0 || dc != 0) addStep(from, dr, dc, white, out)
        }
        return out
    }

    private fun addStep(from: Square, dr: Int, dc: Int, white: Boolean, out: MutableList<ChessMove>) {
        val nr = from.row + dr; val nc = from.col + dc
        if (nr !in 0..7 || nc !in 0..7) return
        val t = board[nr][nc]
        if (t == '.' || t.isUpperCase() != white) out.add(ChessMove(from, Square(nr, nc)))
    }

    private fun addRays(from: Square, dirs: List<Pair<Int, Int>>, white: Boolean, out: MutableList<ChessMove>) {
        for ((dr, dc) in dirs) {
            var nr = from.row + dr; var nc = from.col + dc
            while (nr in 0..7 && nc in 0..7) {
                val t = board[nr][nc]
                if (t == '.') out.add(ChessMove(from, Square(nr, nc)))
                else {
                    if (t.isUpperCase() != white) out.add(ChessMove(from, Square(nr, nc)))
                    break
                }
                nr += dr; nc += dc
            }
        }
    }
}
