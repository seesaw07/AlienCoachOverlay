package com.oruc.aliencoach

object AlienCoachExplainer {

    fun explain(game: ChessGame, res: StockfishResult): String {
        if (res.error != null) {
            return "ENGINE ERROR: ${res.error}\nVerify GitHub Actions downloaded libstockfish.so into app/src/main/jniLibs/arm64-v8a/."
        }
        if (res.bestMoveUci == "none" || res.bestMoveUci.length < 4) {
            return "No legal move found from Stockfish (game over or invalid position)."
        }

        val side = if (game.whiteToMove) "White" else "Black"
        val evalText = if (res.isMate) {
            "Mate in ${res.mateIn}"
        } else {
            val signed = if (game.whiteToMove) res.scoreCp else -res.scoreCp
            val pawns = signed / 100f
            if (pawns >= 0f) "+%.2f".format(pawns) else "%.2f".format(pawns)
        }

        val fromCol = res.bestMoveUci[0] - 'a'
        val fromRow = 8 - (res.bestMoveUci[1] - '0')
        val toCol = res.bestMoveUci[2] - 'a'
        val toRow = 8 - (res.bestMoveUci[3] - '0')
        val moving = if (fromRow in 0..7 && fromCol in 0..7) game.pieceAt(fromRow, fromCol) else '.'
        val captured = if (toRow in 0..7 && toCol in 0..7) game.pieceAt(toRow, toCol) else '.'

        val tactic = when {
            res.isMate -> "Forced checkmate sequence spotted — stay sharp and calculate forcing checks."
            captured != '.' -> "Tactical capture: ${pieceName(moving)} takes ${pieceName(captured)}."
            res.bestMoveUci in listOf("e2e4", "d2d4", "e7e5", "d7d5") -> "Central control: claim the middle squares and open piece lines."
            moving.lowercaseChar() in listOf('n', 'b') -> "Development: activate a minor piece toward the center."
            moving.lowercaseChar() == 'k' -> "King safety: tuck your king away from open files."
            else -> "Positional pressure: improve coordination and restrict opponent counterplay."
        }

        val pvShort = res.pvLine.split(" ").take(5).joinToString(" ")
        return buildString {
            appendLine("[$side to move] Best Hint: ${res.bestMoveUci}  |  Eval: $evalText  |  Depth: ${res.depth}")
            appendLine("Alien Reasoning: $tactic")
            if (pvShort.isNotBlank()) append("Main Line: $pvShort")
        }
    }

    private fun pieceName(p: Char): String = when (p.lowercaseChar()) {
        'p' -> "Pawn"; 'n' -> "Knight"; 'b' -> "Bishop"; 'r' -> "Rook"; 'q' -> "Queen"; 'k' -> "King"; else -> "Piece"
    }
}
