package com.oruc.aliencoach

data class CoachReport(
    val fingerprint: String,
    val moveCount: Int,
    val lastMove: String,
    val phase: String,
    val headline: String,
    val detail: String,
    val spokenLine: String
)

object AlienMagnusEngine {

    private val coreRules = listOf(
        "Control center squares, develop knights and bishops, and castle early.",
        "Align rooks and bishops on open files and diagonals toward the enemy king.",
        "Stack attackers on weak squares around the enemy king before pushing flank pawns.",
        "Check forcing moves first: captures, checks, and forks, plus whether your pieces are defended.",
        "Review the first move where material dropped and name the missed tactic in one sentence."
    )

    fun ruleForIndex(index: Int): String =
        coreRules[index.coerceIn(0, coreRules.lastIndex)]

    fun analyzeMoves(tokens: List<String>, sectorIndex: Int): CoachReport {
        if (tokens.isEmpty()) {
            val fallback = ruleForIndex(sectorIndex)
            return CoachReport(
                fingerprint = "EMPTY_$sectorIndex",
                moveCount = 0,
                lastMove = "-",
                phase = "Idle",
                headline = "Waiting for moves",
                detail = fallback,
                spokenLine = fallback
            )
        }

        val last = tokens.last()
        val prev = tokens.getOrNull(tokens.lastIndex - 1).orEmpty()
        val count = tokens.size
        val phase = when {
            count <= 8 -> "Opening"
            count <= 28 -> "Middlegame"
            else -> "Endgame"
        }

        val (headline, detail) = when {
            last.endsWith("#") ->
                "Checkmate on board" to "King is mated; verify the mating net and move order."
            last.endsWith("+") ->
                "Check ($last)" to "Opponent must answer the check; look for a fork or free capture next."
            last == "O-O" || last == "O-O-O" ->
                "Castled ($last)" to "King tucked; connect rooks and contest open files."
            last.contains("x") && (last.startsWith("Q") || last.startsWith("R")) ->
                "Heavy capture ($last)" to "Verify recapture math and make sure no defender is left hanging."
            last.contains("x") ->
                "Capture ($last)" to "Compare piece values and pawn structure before trading further."
            last.startsWith("Q") && count <= 10 ->
                "Early queen ($last)" to "Watch for tempo gains against the queen with pawns or knights."
            prev.endsWith("+") ->
                "Answered check ($last)" to "Re-check every loose piece on your side before attacking."
            phase == "Opening" ->
                "Opening ($last)" to ruleForIndex(0)
            phase == "Endgame" ->
                "Endgame ($last)" to "Centralize the king and support passed pawns."
            else ->
                "Middlegame ($last)" to ruleForIndex(sectorIndex)
        }

        val fp = tokens.takeLast(6).joinToString("|") + "|$phase"
        return CoachReport(
            fingerprint = fp,
            moveCount = count,
            lastMove = last,
            phase = phase,
            headline = headline,
            detail = detail,
            spokenLine = "$headline. $detail"
        )
    }
}
