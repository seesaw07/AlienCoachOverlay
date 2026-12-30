package com.oruc.aliencoach

object AlienTechCoach {

    private val plainLessons = listOf(
        "Put 1 or 2 pawns near the middle, bring out both knights, and tuck your king behind pawns early. Skip extra edge-pawn pushes.",
        "Aim a bishop or tower straight at the enemy king or queen so they have to waste a turn moving out of the way.",
        "Stack extra attackers on the weak square right next to the enemy king's corner before pushing side pawns.",
        "Before moving, check 3 things: free enemy pieces, checks that hit two targets at once, and any of your own pieces left unguarded.",
        "After a game, open only the first move where you lost a piece and say in 5 words what you missed."
    )

    fun lessonForIndex(index: Int): String =
        plainLessons[index.coerceIn(0, plainLessons.lastIndex)]

    fun coachFromScreenText(rawOcr: String, moduleIndex: Int): String {
        val tokens = extractMoveTokens(rawOcr)
        val lastMove = tokens.lastOrNull().orEmpty()
        val advice = when {
            lastMove.endsWith("#") -> "Game over — you trapped their king. Clean finish."
            lastMove.endsWith("+") -> "You're pressuring their king. Next, look for a free piece or a fork."
            lastMove.contains("x") && (lastMove.startsWith("Q") || lastMove.startsWith("R")) ->
                "Heavy capture landed. Check if your own piece is now hanging before celebrating."
            lastMove.startsWith("Q") && !lastMove.contains("x") ->
                "Big piece brought out early. Push a pawn or knight at it to chase it back and gain free time."
            lastMove == "O-O" || lastMove == "O-O-O" ->
                "King is tucked safe. Now bring your remaining pieces into the middle."
            tokens.isEmpty() ->
                "No move text in frame. Copy FEN/PGN to clipboard or ${lessonForIndex(moduleIndex).replaceFirstChar { it.lowercase() }}"
            tokens.size <= 4 ->
                "Opening phase: ${lessonForIndex(0)}"
            else ->
                lessonForIndex(moduleIndex)
        }
        val seen = if (tokens.isEmpty()) {
            "Board watch (OCR empty)"
        } else {
            "Last moves: ${tokens.takeLast(3).joinToString(", ")}"
        }
        return "$seen\nAlien coach: $advice"
    }

    fun fingerprintMoves(rawOcr: String): String =
        extractMoveTokens(rawOcr).takeLast(6).joinToString("|")

    fun extractMoveTokens(raw: String): List<String> {
        val normalized = raw
            .replace(Regex("\\b\\d+\\.+"), " ")
            .replace(Regex("0-0-0"), "O-O-O")
            .replace(Regex("0-0"), "O-O")
        return normalized.split(Regex("[\\s\\n,;]+"))
            .map { it.trim().trim('.', ')') }
            .filter { tok ->
                tok == "O-O" || tok == "O-O-O" ||
                    tok.matches(Regex("^[KQRBN]?[a-h]?[1-8]?x?[a-h][1-8](=[QRBN])?[+#]?$"))
            }
    }
}
