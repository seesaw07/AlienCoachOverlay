package com.oruc.aliencoach

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object AlienCoachEngine {

    private val pieceValues = mapOf(
        'p' to 1, 'n' to 3, 'b' to 3, 'r' to 5, 'q' to 9, 'k' to 0
    )

    fun gradeBeginnerMove(moveSan: String, fenInput: String): String {
        val cleanMove = moveSan.trim()
        if (cleanMove.isEmpty()) return "Enter a move (e.g. Nf6, g6, e4) or FEN."

        val notes = mutableListOf<String>()
        if (cleanMove.contains("#")) notes.add("Checkmate detected — sector locked.")
        if (cleanMove.contains("+")) notes.add("Check — forces King response.")
        if (cleanMove.startsWith("Q") && !cleanMove.contains("x")) {
            notes.add("Early Queen sortie: check if it can be kicked by Pawns/Knights.")
        }
        if (cleanMove == "O-O" || cleanMove == "O-O-O") {
            notes.add("Castled: King bunker secured.")
        }

        val fenAudit = auditFen(fenInput)
        val base = if (notes.isEmpty()) {
            "Move '$cleanMove' logged. Run Radar Scan: freebies, threats, checks."
        } else {
            notes.joinToString(" ")
        }
        return "$base\n$fenAudit"
    }

    fun auditFen(fenInput: String): String {
        val trimmed = fenInput.trim()
        if (trimmed.isEmpty()) return "FEN: default/unset (paste FEN for material balance)."
        val boardPart = trimmed.split(" ").firstOrNull() ?: return "FEN invalid."
        val ranks = boardPart.split("/")
        if (ranks.size != 8) return "FEN invalid: expected 8 ranks."

        var whiteMat = 0
        var blackMat = 0
        var whiteKing = false
        var blackKing = false

        for (rank in ranks) {
            for (ch in rank) {
                if (ch.isDigit()) continue
                val v = pieceValues[ch.lowercaseChar()] ?: continue
                if (ch.isUpperCase()) {
                    whiteMat += v
                    if (ch == 'K') whiteKing = true
                } else {
                    blackMat += v
                    if (ch == 'k') blackKing = true
                }
            }
        }

        val delta = whiteMat - blackMat
        val balance = when {
            delta > 0 -> "White ahead +$delta"
            delta < 0 -> "Black ahead +${-delta}"
            else -> "Material equal"
        }
        val kingStatus = if (whiteKing && blackKing) "both Kings present" else "WARNING: missing King"
        return "FEN Scan: $balance ($kingStatus)."
    }

    fun fetchLichessCloudEval(fen: String, onResult: (String) -> Unit) {
        Thread {
            try {
                val encoded = URLEncoder.encode(fen.trim(), "UTF-8")
                val url = URL("https://lichess.org/api/cloud-eval?fen=$encoded&multiPv=1")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4000
                    readTimeout = 4000
                    setRequestProperty("Accept", "application/json")
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val pvs = json.optJSONArray("pvs")
                    val first = pvs?.optJSONObject(0)
                    val cp = first?.optInt("cp", Int.MIN_VALUE) ?: Int.MIN_VALUE
                    val best = first?.optString("moves", "")?.split(" ")?.firstOrNull() ?: ""
                    val evalText = if (cp != Int.MIN_VALUE) "${cp / 100.0} pawns" else "mate/eval"
                    onResult("Cloud SF: $evalText | best: $best")
                } else {
                    onResult("Cloud SF unavailable (HTTP ${conn.responseCode}). Using local scan.")
                }
                conn.disconnect()
            } catch (_: Exception) {
                onResult("Offline/timeout — local 3-Second Radar Scan active.")
            }
        }.start()
    }
}
