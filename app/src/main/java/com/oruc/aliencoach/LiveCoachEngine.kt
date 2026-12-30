package com.oruc.aliencoach

import android.graphics.Bitmap

data class LiveCallout(
    val hudText: String,
    val voiceText: String,
    val key: String
)

object LiveCoachEngine {

    private val sanRegex = Regex("""\b([KQRBN]?[a-h]?[1-8]?x?[a-h][1-8](=[QRBN])?[+#]?|O-O(-O)?)\b""")
    private val noiseTokens = listOf("voa", "volte", "5g", "lte", "kb/s", "package ", "import ", "start recording or casting")

    fun sanitizeOcr(raw: String): String = raw.lineSequence()
        .map { it.trim() }
        .filter { line ->
            if (line.isEmpty()) return@filter false
            val l = line.lowercase()
            val isClock = Regex("""^\d{1,2}:\d{2}(\s|$)""").containsMatchIn(l)
            val isBattery = line.endsWith("%") && line.length <= 5
            !isClock && !isBattery && noiseTokens.none { l.contains(it) }
        }
        .joinToString(" ")

    fun evaluateVision(board: Bitmap, rawOcr: String): LiveCallout {
        val snap = BoardVisionEngine.analyzeFrame(board)
        val sanLast = sanRegex.findAll(sanitizeOcr(rawOcr)).map { it.value }.lastOrNull()
        val pct = (snap.avgConfidence * 100).toInt()

        val hasDelta = snap.fromSquare != null && snap.toSquare != null
        val moveTag = when {
            hasDelta -> {
                val piece = snap.movedPiece?.label ?: "Mohra"
                if (snap.isCapture) "$piece ${snap.fromSquare} ne ${snap.toSquare} uda diya"
                else "$piece ${snap.fromSquare} se ${snap.toSquare}"
            }
            sanLast != null -> "Move $sanLast"
            else -> "Radar $pct%"
        }

        val roast = when {
            sanLast?.endsWith("#") == true -> "Abe khatam kar diya kya, alien lobby mein bhejega kya isko?"
            sanLast?.endsWith("+") == true -> "Check de diya bhai, ab bhagne mat dena bhadwe king ko."
            hasDelta && snap.isCapture -> "Maara toh sahi, par pehle dekh le recapture mein tera ghoda toh nahi kat raha."
            hasDelta && snap.movedPiece == PieceKind.QUEEN -> "Rani ko bahar nikaal diya? Chutiye pawn se kick padegi toh royega."
            hasDelta && snap.movedPiece == PieceKind.KNIGHT -> "Ghoda uchal raha hai, outpost aur fork dekh warna bakwas mat kar."
            hasDelta && snap.movedPiece == PieceKind.KING -> "King chhupa liya, ab rooks jod le warna end mein gand phategi."
            hasDelta -> "Center sambhal lawde, free piece mat chhod."
            else -> ""
        }

        val hud = if (roast.isNotEmpty()) "$moveTag — $roast" else "$moveTag — Board jamke baitha hai, chaal chal."
        val voice = if (roast.isEmpty() && sanLast == null) "" else "$moveTag. $roast".trim()
        return LiveCallout(
            hudText = hud,
            voiceText = voice,
            key = "${snap.fingerprint}|${sanLast.orEmpty()}"
        )
    }
}
