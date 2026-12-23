package net.chesscam.android.lichess

import android.content.Context
import android.util.Log
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.chesscam.android.R
import net.chesscam.core.Color
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

/** A refused request, with its HTTP status and Lichess's reason */
class LichessException(val status: Int, val reason: String) : IOException("Lichess answered $status: $reason")

/** Worth retrying, rather than a request Lichess will keep refusing */
fun isTransient(error: Throwable): Boolean =
    if (error is LichessException) error.status == 429 || error.status >= 500 else error is IOException

/** Why a Lichess request failed, as a sentence for the user */
fun Context.describeLichessError(error: Throwable): String = when {
    error is LichessException -> when {
        error.status == 401 -> getString(R.string.lichess_expired)
        error.status == 403 -> getString(R.string.lichess_forbidden)
        error.status == 404 -> getString(R.string.lichess_notFound)
        error.status == 429 -> getString(R.string.lichess_rateLimited)
        error.status >= 500 -> getString(R.string.lichess_serverError)
        error.reason.isNotEmpty() -> getString(R.string.lichess_refusedReason, error.reason)
        else -> getString(R.string.lichess_refusedStatus, error.status.toString())
    }

    error is IOException -> getString(R.string.lichess_unreachable)

    else -> error.message ?: error.toString()
}

/** A study, or a broadcast's round (which is one too) */
data class Study(val id: String, val name: String)

data class OngoingGame(val id: String, val color: Color, val opponent: String)

/** Lichess's API: the counterpart of the web app's api/lichess.ts */
class LichessClient(private val host: HttpUrl = "https://lichess.org".toHttpUrl()) {
    private val client = OkHttpClient()

    // A game's stream is silent between moves, but for a blank line every few seconds
    private val streamClient = client.newBuilder().readTimeout(30, TimeUnit.SECONDS).build()

    private fun request(path: String, token: String?): Request.Builder {
        val builder = Request.Builder().url(checkNotNull(host.resolve(path)))
        return if (token == null) builder else builder.header("Authorization", "Bearer $token")
    }

    /** Sends a request and reads its response on an IO thread, giving up as soon as the coroutine is cancelled */
    private suspend fun <T> send(request: Request, http: OkHttpClient = client, read: suspend (Response) -> T): T =
        withContext(Dispatchers.IO) {
            val call = http.newCall(request)
            // Undispatched, so it is waiting before the blocking call starts
            val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw LichessException(response.code, reason(response.body.string()))
                    read(response)
                }
            } catch (e: IOException) {
                // A cancelled call fails with an IOException, which isn't one to show
                currentCoroutineContext().ensureActive()
                throw e
            } finally {
                canceller.cancel()
            }
        }

    private suspend fun json(request: Request): JSONObject = send(request) { JSONObject(it.body.string()) }

    private suspend fun lines(request: Request, http: OkHttpClient = client, onLine: suspend (JSONObject) -> Unit) =
        send(request, http) { response ->
            val source = response.body.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (line.isNotBlank()) onLine(JSONObject(line))
            }
        }

    /** Lichess's tokens are long-lived and can't be refreshed, so a code is exchanged once, at sign-in */
    suspend fun exchangeCode(code: String, verifier: String, redirectUri: String, clientId: String): String {
        val body = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("code_verifier", verifier)
            .add("redirect_uri", redirectUri)
            .add("client_id", clientId)
            .build()
        return json(request("/api/token", null).post(body).build()).getString("access_token")
    }

    suspend fun revokeToken(token: String) = send(request("/api/token", token).delete().build()) { }

    suspend fun username(token: String): String = json(request("/api/account", token).build()).getString("username")

    /** Imports a game anonymously, so it needs no sign-in, and returns its page on Lichess */
    suspend fun importGame(pgn: String): String {
        val body = FormBody.Builder().add("pgn", pgn).build()
        return json(
            request("/api/import", null).header("Accept", "application/json").post(body).build()
        ).getString("url")
    }

    /** The broadcast rounds the user can push to. The list also has ones they can only view. */
    suspend fun rounds(token: String): List<Study> = buildList {
        lines(request("/api/broadcast/my-rounds", token).header("Accept", NDJSON).build()) { line ->
            if (line.getJSONObject("study").optBoolean("writeable")) {
                val round = line.getJSONObject("round")
                add(Study(round.getString("id"), round.getString("name")))
            }
        }
    }

    /** The user's studies, without those that are broadcast rounds */
    suspend fun studies(token: String, username: String): List<Study> {
        val rounds = rounds(token).map { it.id }.toSet()
        return buildList {
            lines(request("/api/study/by/$username", token).header("Accept", NDJSON).build()) { line ->
                val study = Study(line.getString("id"), line.getString("name"))
                if (study.id !in rounds) add(study)
            }
        }
    }

    suspend fun addToStudy(token: String, studyId: String, name: String, pgn: String) {
        val body = FormBody.Builder().add("pgn", pgn).add("name", name).build()
        send(request("/api/study/$studyId/import-pgn", token).post(body).build()) { }
    }

    suspend fun pushRound(token: String, roundId: String, pgn: String) {
        val body = pgn.toRequestBody("text/plain".toMediaType())
        val result = json(request("/api/broadcast/round/$roundId/push", token).post(body).build())
        // Lichess accepts the push but can still refuse the game in it, which sending it again won't fix
        val games = result.optJSONArray("games") ?: return
        val errors = (0 until games.length()).map {
            games.getJSONObject(it).optString("error")
        }.filter { it.isNotEmpty() }
        if (errors.isNotEmpty()) throw LichessException(422, errors.joinToString("\n"))
    }

    suspend fun ongoingGames(token: String): List<OngoingGame> {
        val games = json(request("/api/account/playing", token).build()).getJSONArray("nowPlaying")
        return (0 until games.length()).map { games.getJSONObject(it) }.map {
            OngoingGame(
                id = it.getString("gameId"),
                color = if (it.getString("color") == "white") Color.WHITE else Color.BLACK,
                opponent = it.getJSONObject("opponent").getString("username")
            )
        }
    }

    suspend fun playMove(token: String, gameId: String, uci: String) =
        send(request("/api/board/game/$gameId/move/$uci", token).post(EMPTY).build()) { }

    /**
     * Retries until Lichess has the move, as the opponent can't reply without it, and calls [onRetry] before each wait.
     * Throws if Lichess refuses the move.
     */
    suspend fun playMoveUntilSent(token: String, gameId: String, uci: String, onRetry: (Exception) -> Unit) {
        var retrying = false
        while (true) {
            try {
                playMove(token, gameId, uci)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unable to send $uci", e)
                // A retry refused as a bad request most likely landed on an earlier attempt, whose answer was lost
                if (retrying && e is LichessException && e.status == 400) return
                if (!isTransient(e)) throw e
                onRetry(e)
                delay(MOVE_RETRY_MS)
                retrying = true
            }
        }
    }

    /**
     * Follows a game until cancelled or refused, or until Lichess ends the stream, as it does when the game is over.
     * Reconnects after a transient failure; Lichess sends the whole game again whenever a stream opens.
     */
    suspend fun followGame(
        token: String,
        gameId: String,
        onState: suspend (LichessGameState) -> Unit,
        onDisconnect: suspend (error: Throwable, reconnecting: Boolean) -> Unit
    ) {
        while (true) {
            try {
                val parser = GameStreamParser()
                val request = request("/api/board/game/stream/$gameId", token).header("Accept", NDJSON).build()
                lines(request, streamClient) { event -> parser.parse(event)?.let { onState(it) } }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Lichess game stream failed", e)
                onDisconnect(e, isTransient(e))
                if (!isTransient(e)) return
                delay(STREAM_RETRY_MS)
            }
        }
    }

    companion object {
        private const val TAG = "Lichess"
        private const val NDJSON = "application/x-ndjson"
        private const val MOVE_RETRY_MS = 2000L
        private const val STREAM_RETRY_MS = 5000L
        private val EMPTY: RequestBody = ByteArray(0).toRequestBody()

        /** Lichess explains most refusals as {"error": "..."} */
        internal fun reason(details: String): String = try {
            JSONObject(details).opt("error") as? String ?: details.trim()
        } catch (_: JSONException) {
            details.trim()
        }
    }
}
