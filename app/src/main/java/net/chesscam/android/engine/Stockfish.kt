package net.chesscam.android.engine

import android.os.Process.THREAD_PRIORITY_BACKGROUND
import android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE
import android.os.Process.getThreadPriority
import android.os.Process.myTid
import android.os.Process.setThreadPriority
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * Runs the Stockfish at [path] on the latest of [fens] for as long as it's collected. Fails with an IOException if
 * Stockfish can't start, or stops.
 */
fun stockfish(path: String, fens: Flow<String>): Flow<Analysis> = callbackFlow {
    val process = startBehind(path)
    val input = process.outputStream.bufferedWriter()
    val search = Search {
        input.write("$it\n")
        input.flush()
    }
    launch {
        try {
            // Reading can't be cancelled, but ends when the process does
            process.inputStream.bufferedReader().forEachLine { line -> search.onLine(line)?.let { trySend(it) } }
            close(IOException("Stockfish stopped"))
        } catch (e: IOException) {
            close(e)
        }
    }
    launch {
        try {
            search.start()
            fens.collect(search::analyse)
        } catch (e: IOException) {
            close(e)
        }
    }
    awaitClose { process.destroy() }
}.conflate().flowOn(Dispatchers.IO)

/** Starts a program that gives way to reading the board, as it takes its priority from the thread that starts it */
private fun startBehind(path: String): Process {
    val tid = myTid()
    val before = getThreadPriority(tid)
    // Any lower and Android would keep it to the slowest cores
    setThreadPriority(THREAD_PRIORITY_BACKGROUND + THREAD_PRIORITY_MORE_FAVORABLE)
    try {
        return ProcessBuilder(path).redirectErrorStream(true).start()
    } finally {
        setThreadPriority(before)
    }
}

/**
 * The UCI conversation, on one position at a time. A new position stops the current search, whose lines are ignored
 * until Stockfish confirms the stop with a bestmove.
 */
class Search(private val send: (String) -> Unit) {
    private var ready = false
    private var searching = false
    private var current: String? = null
    private var pending: String? = null

    fun start() = send("uci")

    @Synchronized
    fun analyse(fen: String) {
        if (fen == (pending ?: current)) return
        pending = fen
        if (!ready) return
        if (searching) send("stop") else startPending()
    }

    @Synchronized
    fun onLine(line: String): Analysis? {
        val fen = current
        if (line == "uciok") {
            ready = true
            startPending()
        } else if (line.startsWith("bestmove")) {
            searching = false
            startPending()
        } else if (searching && pending == null && fen != null) {
            return parseScore(line)?.let { Analysis(fen, it.toWhite(fen)) }
        }
        return null
    }

    private fun startPending() {
        val fen = pending ?: return
        current = fen
        pending = null
        searching = true
        send("position fen $fen")
        send("go depth $DEPTH")
    }

    private companion object {
        /** As the web app: far stronger than any player, and quick */
        const val DEPTH = 20
    }
}
