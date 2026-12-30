package com.oruc.aliencoach

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

enum class PieceKind(val fenLight: Char, val fenDark: Char, val label: String) {
    KING('K', 'k', "King"),
    QUEEN('Q', 'q', "Queen"),
    ROOK('R', 'r', "Rook"),
    BISHOP('B', 'b', "Bishop"),
    KNIGHT('N', 'n', "Knight"),
    PAWN('P', 'p', "Pawn");

    fun fenChar(isWhite: Boolean): Char = if (isWhite) fenLight else fenDark
}

data class GlyphPrediction(
    val kind: PieceKind,
    val isWhite: Boolean,
    val confidence: Float,
    val isHeuristic: Boolean = true
)

object PieceGlyphClassifier {

    fun classify(cell: Bitmap, boardBgLuma: Float): GlyphPrediction? {
        if (cell.isRecycled || cell.width < 4 || cell.height < 4) return null
        val size = 24
        val s = Bitmap.createScaledBitmap(cell, size, size, true)

        var fgCount = 0
        var sumY = 0f
        var topFg = 0
        var midFg = 0
        var botFg = 0
        var leftFg = 0
        var rightFg = 0
        var edgeTransitions = 0
        var fgR = 0f
        var fgG = 0f
        var fgB = 0f

        for (y in 0 until size) {
            var prev = false
            for (x in 0 until size) {
                val px = s.getPixel(x, y)
                val lum = 0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)
                val isFg = abs(lum - boardBgLuma) > 28f
                if (isFg) {
                    fgCount++
                    sumY += y
                    fgR += Color.red(px)
                    fgG += Color.green(px)
                    fgB += Color.blue(px)
                    when {
                        y < size / 3 -> topFg++
                        y < (size * 2) / 3 -> midFg++
                        else -> botFg++
                    }
                    if (x < size / 2) leftFg++ else rightFg++
                }
                if (x > 0 && isFg != prev) edgeTransitions++
                prev = isFg
            }
        }
        s.recycle()

        if (fgCount < 36) return null

        val avgLum = 0.299f * (fgR / fgCount) + 0.587f * (fgG / fgCount) + 0.114f * (fgB / fgCount)
        val isWhite = avgLum >= boardBgLuma
        val centroidY = (sumY / fgCount) / size
        val asymmetryX = abs(leftFg - rightFg).toFloat() / fgCount.coerceAtLeast(1)
        val topRatio = topFg.toFloat() / fgCount
        val botRatio = botFg.toFloat() / fgCount
        val edgeDensity = edgeTransitions.toFloat() / (size * size)

        val kind = when {
            fgCount < 95 && centroidY > 0.45f -> PieceKind.PAWN
            asymmetryX > 0.18f && topRatio in 0.18f..0.46f -> PieceKind.KNIGHT
            edgeDensity > 0.27f && topRatio >= 0.26f -> PieceKind.QUEEN
            topRatio >= 0.34f && asymmetryX <= 0.18f -> PieceKind.KING
            botRatio >= 0.38f && edgeDensity <= 0.24f -> PieceKind.ROOK
            else -> PieceKind.BISHOP
        }

        val confidence = (0.52f + (1f - (asymmetryX * 0.5f).coerceAtMost(0.35f)) * 0.33f).coerceIn(0.45f, 0.90f)
        return GlyphPrediction(kind = kind, isWhite = isWhite, confidence = confidence, isHeuristic = true)
    }
}
