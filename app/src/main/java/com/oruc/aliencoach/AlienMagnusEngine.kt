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

    fun analyzeMoves(tokens: List<String>, sectorIndex: Int): CoachReport {
        if (tokens.isEmpty()) {
            val fallback = AlienTechCoach.lessonForIndex(sectorIndex)
            return CoachReport(
                fingerprint = "EMPTY_$sectorIndex",
                moveCount = 0,
                lastMove = "-",
                phase = "Idle",
                headline = "No moves read yet",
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
                "Checkmate on the board" to "King is trapped. Verify no stalemate tricks were missed on the way."
            last.endsWith("+") ->
                "Check delivered ($last)" to "Opponent must answer the check. Look for a forcing follow-up or a free defender."
            last == "O-O" || last == "O-O-O" ->
                "King castled ($last)" to "King safety improved. Connect your rooks and contest the open files."
            last.contains("x") && (last.startsWith("Q") || last.startsWith("R")) ->
                "Heavy capture ($last)" to "Check recapture math first: count attackers vs defenders on that square before trading queens."
            last.contains("x") ->
                "Exchange ($last)" to "Compare piece values and pawn structure. Avoid opening a file straight onto your uncastled king."
            last.startsWith("Q") && count <= 10 ->
                "Early queen move ($last)" to "Queens get chased by pawns and knights. Only stay out if you have concrete tactics."
            prev.endsWith("+") ->
                "Answered check with $last" to "Now re-check every loose piece on your side before launching another attack."
            phase == "Opening" ->
                "Developing ($last)" to AlienTechCoach.lessonForIndex(0)
            phase == "Endgame" ->
                "Endgame ($last)" to "Activate your king toward the center and push passed pawns with rook/king support."
            else ->
                "Middlegame ($last)" to AlienTechCoach.lessonForIndex(sectorIndex)
        }

        val fp = tokens.takeLast(6).joinToString("|") + "|$phase|$sectorIndex"
        val spoken = "$headline. $detail"
        return CoachReport(
            fingerprint = fp,
            moveCount = count,
            lastMove = last,
            phase = phase,
            headline = headline,
            detail = detail,
            spokenLine = spoken
        )
    }
}
