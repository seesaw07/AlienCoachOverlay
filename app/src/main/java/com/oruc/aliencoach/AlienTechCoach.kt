package com.oruc.aliencoach

object AlienTechCoach {

    fun lessonForIndex(index: Int): String =
        AlienMagnusEngine.ruleForIndex(index)

    fun coachFromScreenText(rawOcr: String, moduleIndex: Int): String {
        val tokens = extractMoveTokens(rawOcr)
        val report = AlienMagnusEngine.analyzeMoves(tokens, moduleIndex)
        if (tokens.isNotEmpty()) {
            return "Last moves: ${tokens.takeLast(3).joinToString(", ")} [${report.phase}]\nAlien coach: ${report.headline} — ${report.detail}"
        }
        val snippet = rawOcr.lineSequence()
            .map { it.trim() }
            .filter { it.length >= 3 }
            .filterNot {
                val l = it.lowercase()
                l.contains("start recording") || l.contains("auto:") || l.contains("voice:")
            }
            .take(2)
            .joinToString(" / ")
            .take(80)
        val prefix = if (snippet.isEmpty()) "No SAN in frame (use CLIP or show move list)" else "Screen: $snippet"
        return "$prefix\nAlien coach: ${report.headline} — ${report.detail}"
    }

    fun fingerprintMoves(rawOcr: String): String {
        val tokens = extractMoveTokens(rawOcr)
        if (tokens.isNotEmpty()) return AlienMagnusEngine.analyzeMoves(tokens, 0).fingerprint
        val norm = rawOcr.replace(Regex("\\s+"), " ").trim().take(48)
        return if (norm.isEmpty()) "EMPTY_0" else "TXT_${norm.hashCode()}"
    }

    fun extractMoveTokens(raw: String): List<String> {
        val normalized = raw
            .replace(Regex("\\b\\d+\\.+"), " ")
            .replace(Regex("0-0-0"), "O-O-O")
            .replace(Regex("0-0"), "O-O")
        return normalized.split(Regex("[\\s\\n,;]+"))
            .map { it.trim().trim('.', ')', '(') }
            .filter { tok ->
                tok == "O-O" || tok == "O-O-O" ||
                    tok.matches(Regex("^[KQRBN]?[a-h]?[1-8]?x?[a-h][1-8](=[QRBN])?[+#]?$"))
            }
    }
}
