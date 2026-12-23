package net.chesscam.android.lichess

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.edit
import androidx.core.net.toUri
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.chesscam.android.R

data class User(val token: String, val username: String)

/** OAuth's proof that the app that asked to sign in is the one that finishes (RFC 7636) */
object Pkce {
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun randomString(): String = encoder.encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })

    fun challenge(verifier: String): String =
        encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
}

/** The Lichess account, which the user signs in to in a browser tab over the app */
class LichessAuth(private val context: Context, private val client: LichessClient, private val scope: CoroutineScope) {
    // Private to the app, and left out of backups (see the manifest)
    private val prefs = context.getSharedPreferences("lichess", Context.MODE_PRIVATE)
    private val _user = MutableStateFlow(savedUser())
    private val _error = MutableStateFlow<String?>(null)

    val user = _user.asStateFlow()
    val error = _error.asStateFlow()

    private fun savedUser(): User? {
        val token = prefs.getString(TOKEN, null) ?: return null
        return User(token, prefs.getString(USERNAME, null) ?: return null)
    }

    fun dismissError() {
        _error.value = null
    }

    fun signIn(activity: Activity) {
        dismissError()
        val verifier = Pkce.randomString()
        val state = Pkce.randomString()
        // Saved, as Android may stop the app while the browser is in front
        prefs.edit { putString(VERIFIER, verifier).putString(STATE, state) }
        val url = "https://lichess.org/oauth".toUri().buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", Pkce.challenge(verifier))
            .appendQueryParameter("scope", "study:write study:read board:play")
            .appendQueryParameter("state", state)
            .build()
        try {
            CustomTabsIntent.Builder().build().launchUrl(activity, url)
        } catch (e: ActivityNotFoundException) {
            fail(e)
        }
    }

    /** Finishes signing in, from the address Lichess returned to */
    fun onRedirect(uri: Uri) {
        val verifier = prefs.getString(VERIFIER, null) ?: return
        val state = prefs.getString(STATE, null)
        prefs.edit { remove(VERIFIER).remove(STATE) }
        // The user said no
        if (uri.getQueryParameter("error") == "access_denied") return
        val code = uri.getQueryParameter("code")
        if (code == null || uri.getQueryParameter("state") != state) {
            fail(IllegalStateException(uri.getQueryParameter("error_description") ?: "Lichess's answer didn't match"))
            return
        }
        scope.launch {
            try {
                val token = client.exchangeCode(code, verifier, REDIRECT_URI, CLIENT_ID)
                // Both together, so a failed account lookup doesn't leave a token without a username
                val user = User(token, client.username(token))
                prefs.edit { putString(TOKEN, user.token).putString(USERNAME, user.username) }
                _user.value = user
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    fun signOut() {
        val token = _user.value?.token ?: return
        prefs.edit { clear() }
        _user.value = null
        scope.launch {
            try {
                client.revokeToken(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Unable to revoke the Lichess token", e)
            }
        }
    }

    private fun fail(error: Exception) {
        Log.e(TAG, "Unable to sign in to Lichess", error)
        _error.value = context.getString(R.string.lichess_signInFailed, context.describeLichessError(error))
    }

    companion object {
        private const val TAG = "LichessAuth"
        private const val CLIENT_ID = "chesscam-android"

        // Also in the manifest, so Android opens the app for it
        const val REDIRECT_URI = "net.chesscam.android://oauth"
        private const val TOKEN = "token"
        private const val USERNAME = "username"
        private const val VERIFIER = "verifier"
        private const val STATE = "state"
    }
}
