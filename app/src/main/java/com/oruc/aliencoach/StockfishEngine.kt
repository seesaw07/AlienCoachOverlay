package com.oruc.aliencoach

import android.content.Context
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit

data class StockfishResult(
    val bestMoveUci: String,
    val scoreCp: Int,
    val isMate: Boolean,
    val mateIn: Int,
    val pvLine: String,
    val depth: Int,
    val error: String? = null
)

class StockfishEngine(private val context: Context) {

    fun analyze(fen: String, depth: Int = 12): StockfishResult {
        val bin = File(context.applicationInfo.nativeLibraryDir, "libstockfish.so")
        if (!bin.exists() || !bin.canExecute()) {
            return StockfishResult("none", 0, false, 0, "", 0, "libstockfish.so not found in nativeLibraryDir")
        }

        var proc: Process? = null
        return try {
            proc = ProcessBuilder(bin.absolutePath)
                .redirectErrorStream(true)
                .start()
            val writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
            val reader = BufferedReader(InputStreamReader(proc.inputStream))

            writer.write("uci\nisready\nposition fen $fen\ngo depth $depth\n")
            writer.flush()

            var bestMove = "none"
            var scoreCp = 0
            var isMate = false
            var mateIn = 0
            var pvLine = ""
            var lastDepth = 0
            val deadline = System.currentTimeMillis() + 6000L

            while (System.currentTimeMillis() < deadline) {
                val line = reader.readLine() ?: break
                if (line.contains(" depth ")) {
                    line.substringAfter(" depth ").substringBefore(" ").toIntOrNull()?.let { lastDepth = it }
                }
                if (line.contains(" score cp ")) {
                    isMate = false
                    line.substringAfter(" score cp ").substringBefore(" ").toIntOrNull()?.let { scoreCp = it }
                } else if (line.contains(" score mate ")) {
                    isMate = true
                    mateIn = line.substringAfter(" score mate ").substringBefore(" ").toIntOrNull() ?: 1
                    scoreCp = if (mateIn >= 0) 9900 else -9900
                }
                if (line.contains(" pv ")) {
                    pvLine = line.substringAfter(" pv ").trim()
                }
                if (line.startsWith("bestmove ")) {
                    bestMove = line.removePrefix("bestmove ").substringBefore(" ").trim()
                    break
                }
            }

            runCatching {
                writer.write("quit\n")
                writer.flush()
            }
            proc.waitFor(300, TimeUnit.MILLISECONDS)
            StockfishResult(bestMove, scoreCp, isMate, mateIn, pvLine, lastDepth)
        } catch (t: Throwable) {
            StockfishResult("none", 0, false, 0, "", 0, t.message ?: "Stockfish error")
        } finally {
            proc?.destroyForcibly()
        }
    }
}
