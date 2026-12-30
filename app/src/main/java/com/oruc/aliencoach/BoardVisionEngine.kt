package com.oruc.aliencoach

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

data class SquareCell(
    val square: String,
    val occupied: Boolean,
    val prediction: GlyphPrediction?,
    val hash64: Long
)

data class BoardSnapshot(
    val fenPlacement: String,
    val fromSquare: String?,
    val toSquare: String?,
    val movedPiece: PieceKind?,
    val isCapture: Boolean,
    val avgConfidence: Float,
    val fingerprint: String
)

object BoardVisionEngine {

    private val files = listOf('a', 'b', 'c', 'd', 'e', 'f', 'g', 'h')
    private var previousCells: Array<SquareCell>? = null
    private var pendingFingerprint: String = ""
    private var pendingStreak: Int = 0
    var boardFlipped: Boolean = false

    fun reset() {
        previousCells = null
        pendingFingerprint = ""
        pendingStreak = 0
    }

    fun setFlipped(flipped: Boolean) {
        if (boardFlipped != flipped) {
            boardFlipped = flipped
            reset()
        }
    }

    fun hasValidDimensions(bmp: Bitmap): Boolean =
        !bmp.isRecycled && bmp.width >= 64 && bmp.height >= 64

    fun analyzeFrame(fullBitmap: Bitmap): BoardSnapshot {
        if (!hasValidDimensions(fullBitmap)) {
            return BoardSnapshot("", null, null, null, false, 0f, "INVALID_FRAME")
        }
        val rect = locateBoardBounds(fullBitmap)
        val cells = sampleCells(fullBitmap, rect)
        val fen = buildFenPlacement(cells)
        val prev = previousCells
        previousCells = cells

        val confidences = cells.mapNotNull { it.prediction?.confidence }
        val avgConf = if (confidences.isEmpty()) 0f else confidences.average().toFloat()

        if (prev == null || prev.size != 64) {
            return BoardSnapshot(fen, null, null, null, false, avgConf, "INIT_$fen")
        }

        val vacated = mutableListOf<SquareCell>()
        val arrived = mutableListOf<SquareCell>()

        for (i in 0 until 64) {
            val oldC = prev[i]
            val newC = cells[i]
            val diffBits = java.lang.Long.bitCount(oldC.hash64 xor newC.hash64)
            val changed = oldC.occupied != newC.occupied ||
                oldC.prediction?.kind != newC.prediction?.kind ||
                oldC.prediction?.isWhite != newC.prediction?.isWhite ||
                diffBits >= 16

            if (oldC.occupied && (!newC.occupied || changed)) vacated.add(oldC)
            if (newC.occupied && (!oldC.occupied || changed)) arrived.add(newC)
        }

        val fromCell = vacated.maxByOrNull { it.prediction?.confidence ?: 0f }
        val toCell = arrived.maxByOrNull { it.prediction?.confidence ?: 0f }
        val isCapture = fromCell != null && toCell != null &&
            prev.firstOrNull { it.square == toCell.square }?.occupied == true

        val movedPiece = toCell?.prediction?.kind ?: fromCell?.prediction?.kind
        val rawFp = "${fromCell?.square.orEmpty()}->${toCell?.square.orEmpty()}|$isCapture"

        if (fromCell != null && toCell != null && fromCell.square != toCell.square) {
            if (rawFp == pendingFingerprint) pendingStreak++ else {
                pendingFingerprint = rawFp
                pendingStreak = 1
            }
        } else {
            pendingStreak = 0
            pendingFingerprint = ""
        }

        val confirmed = pendingStreak >= 2 && fromCell != null && toCell != null
        val confirmedFrom = if (confirmed) fromCell?.square else null
        val confirmedTo = if (confirmed) toCell?.square else null
        val fp = if (confirmed) "$confirmedFrom->$confirmedTo|$isCapture" else "STEADY_$fen"

        return BoardSnapshot(
            fenPlacement = fen,
            fromSquare = confirmedFrom,
            toSquare = confirmedTo,
            movedPiece = if (confirmed) movedPiece else null,
            isCapture = isCapture,
            avgConfidence = avgConf,
            fingerprint = fp
        )
    }

    private data class RectPx(val left: Int, val top: Int, val size: Int)

    private fun locateBoardBounds(bmp: Bitmap): RectPx {
        val w = bmp.width
        val h = bmp.height
        val size = minOf(w, (h * 0.62f).toInt()).coerceAtLeast(64)
        val left = ((w - size) / 2).coerceAtLeast(0)
        val fallbackTop = ((h - size) * 0.36f).toInt().coerceIn(0, (h - size).coerceAtLeast(0))

        val sample = Bitmap.createScaledBitmap(bmp, 128, 128, true)
        var bestTop = fallbackTop
        var bestScore = -1f

        val startY = (128 * 0.12f).toInt()
        val endY = (128 * 0.72f).toInt()
        for (y in startY..endY step 4) {
            var score = 0f
            for (x in 8 until 120 step 8) {
                val c1 = sample.getPixel(x, y)
                val c2 = sample.getPixel(x, (y + 14).coerceAtMost(127))
                score += (abs(Color.red(c1) - Color.red(c2)) +
                    abs(Color.green(c1) - Color.green(c2)) +
                    abs(Color.blue(c1) - Color.blue(c2))) / 3f
            }
            if (score > bestScore) {
                bestScore = score
                bestTop = ((y / 128f) * h).toInt()
            }
        }
        sample.recycle()

        val chosenTop = if (bestScore < 180f) fallbackTop else bestTop
        return RectPx(left, chosenTop.coerceIn(0, (h - size).coerceAtLeast(0)), size)
    }

    private fun sampleCells(bmp: Bitmap, rect: RectPx): Array<SquareCell> {
        val tilePx = (rect.size / 8f).coerceAtLeast(8f)
        return Array(64) { idx ->
            val rankIdx = idx / 8
            val fileIdx = idx % 8
            val fileChar = if (boardFlipped) files[7 - fileIdx] else files[fileIdx]
            val rankNum = if (boardFlipped) (rankIdx + 1) else (8 - rankIdx)
            val sq = "$fileChar$rankNum"

            val x0 = (rect.left + fileIdx * tilePx).toInt().coerceIn(0, bmp.width - 1)
            val y0 = (rect.top + rankIdx * tilePx).toInt().coerceIn(0, bmp.height - 1)
            val w = tilePx.toInt().coerceAtMost(bmp.width - x0).coerceAtLeast(1)
            val h = tilePx.toInt().coerceAtMost(bmp.height - y0).coerceAtLeast(1)

            val cell = Bitmap.createBitmap(bmp, x0, y0, w, h)
            val bgLuma = estimateBorderLuma(cell)
            val pred = PieceGlyphClassifier.classify(cell, bgLuma)
            val hash = computeDHash(cell)
            cell.recycle()

            SquareCell(sq, pred != null, pred, hash)
        }
    }

    private fun buildFenPlacement(cells: Array<SquareCell>): String {
        val ranks = mutableListOf<String>()
        for (r in 0 until 8) {
            var empty = 0
            val sb = StringBuilder()
            for (f in 0 until 8) {
                val pred = cells[r * 8 + f].prediction
                if (pred == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(pred.kind.fenChar(pred.isWhite))
                }
            }
            if (empty > 0) sb.append(empty)
            ranks.add(sb.toString())
        }
        return ranks.joinToString("/")
    }

    private fun estimateBorderLuma(cell: Bitmap): Float {
        val s = Bitmap.createScaledBitmap(cell, 16, 16, true)
        var sum = 0f
        var count = 0
        for (i in 0 until 16) {
            val pts = listOf(
                s.getPixel(i, 0), s.getPixel(i, 15),
                s.getPixel(0, i), s.getPixel(15, i)
            )
            for (px in pts) {
                sum += 0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)
                count++
            }
        }
        s.recycle()
        return if (count == 0) 128f else sum / count
    }

    private fun computeDHash(cell: Bitmap): Long {
        val s = Bitmap.createScaledBitmap(cell, 9, 8, true)
        var hash = 0L
        var bit = 0
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val l1 = 0.299f * Color.red(s.getPixel(x, y)) + 0.587f * Color.green(s.getPixel(x, y)) + 0.114f * Color.blue(s.getPixel(x, y))
                val l2 = 0.299f * Color.red(s.getPixel(x + 1, y)) + 0.587f * Color.green(s.getPixel(x + 1, y)) + 0.114f * Color.blue(s.getPixel(x + 1, y))
                if (l1 > l2) hash = hash or (1L shl bit)
                bit++
            }
        }
        s.recycle()
        return hash
    }
}
