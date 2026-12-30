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
        val report = AlienMagnusEngine.analyzeMoves(tokens, moduleIndex)
        val seen = if (tokens.isEmpty()) {
            "Board watch (OCR empty)"
        } else {
            "Last moves: ${tokens.takeLast(3).joinToString(", ")} [${report.phase}]"
        }
        return "$seen\nAlien coach: ${report.headline} — ${report.detail}"
    }

    fun fingerprintMoves(rawOcr: String): String {
        val tokens = extractMoveTokens(rawOcr)
        return AlienMagnusEngine.analyzeMoves(tokens, 0).fingerprint
    }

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
