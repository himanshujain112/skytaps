// SPDX-License-Identifier: AGPL-3.0-or-later
// MobileRun Portal, Copyright (C) 2025 Niels Schmidt and contributors.
// Modified for Skytaps by Skytaps contributors on 2026-12-19. See NOTICE.md.

package io.github.himanshujain112.skytaps.skydive

import android.content.Context
import android.net.Uri
import android.util.Log
import io.github.himanshujain112.skytaps.chat.AccountFile
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeUnit

/**
 * "Sign in with ChatGPT" for Skydive: OAuth authorization code with PKCE, received on a one-shot
 * loopback listener. Tokens are kept encrypted with a key that never leaves the Android keystore.
 */
internal object ChatGptAccount {
    private const val TAG = "ChatGptAccount"
    private const val ISSUER = "https://auth.openai.com"
    private const val CLIENT_ID = "app_EMoamEEZ73f0CkXaXp7hrann"
    private const val PORT = 1455
    private const val REDIRECT = "http://127.0.0.1:$PORT/auth/callback"
    private const val SCOPE = "openid profile email offline_access"
    const val RETURN_URI = "skytaps://chatgpt-signed-in"
    private const val FILE = "skydive.bin"
    private const val KEY_ALIAS = "skytaps.skydive.v1"
    private const val LISTEN_MS = 180_000
    private const val UNREACHABLE = "Could not reach ChatGPT"

    data class Tokens(
        val access: String,
        val refresh: String,
        val idToken: String,
        val expiresAt: Long,
        val accountId: String?,
        val email: String?,
    )

    class SignInError(message: String) : Exception(message)

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private val store = Any()
    private var loaded = false
    private var cached: Tokens? = null

    // Bumped on sign-out: token work that started before it must not store its result.
    @Volatile private var signOuts = 0
    @Volatile private var listening: ServerSocket? = null

    // --- Sign-in -------------------------------------------------------------------------------

    class Pending(val authorizeUrl: Uri, internal val verifier: String, internal val state: String) {
        @Volatile internal var cancelled = false
        @Volatile internal var call: Call? = null
    }

    @Volatile private var attempt: Pending? = null

    fun begin(): Pending {
        val verifier = randomToken(32)
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val state = randomToken(32)
        val url = Uri.parse("$ISSUER/oauth/authorize").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("redirect_uri", REDIRECT)
            .appendQueryParameter("scope", SCOPE)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("id_token_add_organizations", "true")
            .appendQueryParameter("codex_cli_simplified_flow", "true")
            .appendQueryParameter("state", state)
            .build()
        return Pending(url, verifier, state)
    }

    /**
     * Blocks until the browser returns to the loopback address, then exchanges the code.
     * Call from a background thread, and open [Pending.authorizeUrl] only after this has started listening
     * (signalled through [ready]).
     */
    fun complete(context: Context, pending: Pending, ready: () -> Unit): Tokens {
        listening?.close()
        val server = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 4)
            }
        } catch (_: IOException) {
            throw SignInError("Couldn't start sign-in. Close other sign-in windows and try again.")
        }
        listening = server
        attempt = pending
        try {
            server.soTimeout = LISTEN_MS
            ready()
            while (true) {
                val socket = try {
                    server.accept()
                } catch (e: SocketTimeoutException) {
                    throw SignInError("Sign-in timed out")
                } catch (_: IOException) {
                    if (pending.cancelled) throw CancellationException()
                    throw SignInError("Sign-in was cancelled")
                }
                socket.use {
                    it.soTimeout = 10_000
                    val line = it.getInputStream().bufferedReader().readLine().orEmpty()
                    val target = line.split(' ').getOrNull(1).orEmpty()
                    val query = Uri.parse("http://localhost$target")
                    if (query.path != "/auth/callback" || query.getQueryParameter("state") != pending.state) {
                        respond(it.getOutputStream(), 404, "Not found")
                        return@use
                    }
                    val code = query.getQueryParameter("code")?.takeIf { c -> c.isNotBlank() }
                    respond(it.getOutputStream(), 200, if (code != null) "signed-in" else "failed")
                    if (code == null) throw SignInError("Sign-in was cancelled")
                    server.close()
                    val tokens = exchangeWithRetry(code, pending)
                    synchronized(store) {
                        if (pending.cancelled) throw CancellationException()
                        save(context, tokens)
                    }
                    return tokens
                }
            }
        } finally {
            server.close()
            if (listening === server) listening = null
            if (attempt === pending) attempt = null
        }
    }

    fun cancel() {
        attempt?.let {
            it.cancelled = true
            it.call?.cancel()
        }
        runCatching { listening?.close() }
    }

    private fun respond(out: java.io.OutputStream, status: Int, outcome: String) {
        val page = when (outcome) {
            "signed-in" -> page("Signed in", "You can return to Skytaps.", true)
            "failed" -> page("Sign-in failed", "Return to Skytaps and try again.", true)
            else -> "Not found"
        }
        val body = page.toByteArray()
        val reason = if (status == 200) "OK" else "Not Found"
        out.write(("HTTP/1.1 $status $reason\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n").toByteArray())
        out.write(body)
        out.flush()
    }

    private fun page(title: String, line: String, back: Boolean): String {
        val link = if (back) "<p><a href=\"$RETURN_URI\">Open Skytaps</a></p><script>location.href='$RETURN_URI'</script>" else ""
        return "<!doctype html><meta name=viewport content='width=device-width,initial-scale=1'><title>$title</title>" +
            "<body style='font-family:sans-serif;text-align:center;padding:48px 24px'><h2>$title</h2><p>$line</p>$link</body>"
    }

    /** The browser may still be in front, where background network can be held back briefly. */
    private fun exchangeWithRetry(code: String, pending: Pending): Tokens {
        var tries = 0
        while (true) {
            try {
                return exchange(code, pending)
            } catch (e: SignInError) {
                if (pending.cancelled) throw CancellationException()
                if (e.message != UNREACHABLE || ++tries > 2) throw e
                Thread.sleep(1_500)
            }
        }
    }

    private fun exchange(code: String, pending: Pending): Tokens {
        if (pending.cancelled) throw CancellationException()
        val verifier = pending.verifier
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT)
            .add("client_id", CLIENT_ID)
            .add("code_verifier", verifier)
            .build()
        return tokenRequest(Request.Builder().url("$ISSUER/oauth/token").post(form).build(), null) { pending.call = it }
    }

    // --- Tokens ----------------------------------------------------------------------------------

    fun signedIn(context: Context) = load(context) != null

    fun email(context: Context) = load(context)?.email

    /** A valid access token, refreshed when it is about to expire. Blocking; call off the main thread. */
    @Synchronized
    fun accessToken(context: Context, force: Boolean = false): Tokens {
        val startedAt = signOuts
        val current = load(context) ?: throw SignInError("Sign in with ChatGPT first")
        if (!force && current.expiresAt - System.currentTimeMillis() > 60_000) return current
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", current.refresh)
            .add("client_id", CLIENT_ID)
            .build()
        val refreshed = try {
            tokenRequest(Request.Builder().url("$ISSUER/oauth/token").post(form).build(), current)
        } catch (e: SignInError) {
            Log.w(TAG, "Refresh failed: ${e.message}")
            throw e
        }
        synchronized(store) {
            if (signOuts != startedAt) throw SignInError("Signed out")
            save(context, refreshed)
        }
        return refreshed
    }

    fun signOut(context: Context) {
        synchronized(store) {
            signOuts++
            cached = null
            loaded = true
            context.applicationContext.let { store(it).clear() }
            runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(KEY_ALIAS) }
        }
    }

    private fun tokenRequest(request: Request, previous: Tokens?, track: (Call) -> Unit = {}): Tokens {
        val body = try {
            http.newCall(request).also(track).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    if (response.code == 400 || response.code == 401) throw SignInError("Signed out by ChatGPT, sign in again")
                    throw SignInError("ChatGPT sign-in failed (HTTP ${response.code})")
                }
                JSONObject(text)
            }
        } catch (e: IOException) {
            throw SignInError(UNREACHABLE)
        }
        val idToken = body.optString("id_token").ifEmpty { previous?.idToken.orEmpty() }
        val claims = jwtClaims(idToken)
        val auth = claims?.optJSONObject("https://api.openai.com/auth")
        return Tokens(
            access = body.getString("access_token"),
            refresh = body.optString("refresh_token").ifEmpty { previous?.refresh ?: throw SignInError("No refresh token") },
            idToken = idToken,
            expiresAt = System.currentTimeMillis() + body.optLong("expires_in", 3600) * 1000,
            accountId = auth?.optString("chatgpt_account_id")?.ifEmpty { null } ?: previous?.accountId,
            email = claims?.optString("email")?.ifEmpty { null } ?: previous?.email,
        )
    }

    private fun jwtClaims(jwt: String): JSONObject? = runCatching {
        JSONObject(String(android.util.Base64.decode(jwt.split('.')[1],
            android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)))
    }.getOrNull()

    // --- Storage ---------------------------------------------------------------------------------

    private fun store(context: Context) = AccountFile(context.applicationContext, FILE, KEY_ALIAS)

    @Synchronized
    private fun load(context: Context): Tokens? {
        if (loaded) return cached
        val file = store(context)
        val tokens = runCatching {
            val json = file.read()
            if (!json.has("access")) null else Tokens(
                json.getString("access"), json.getString("refresh"), json.optString("id"),
                json.optLong("expires"), json.optString("account").ifEmpty { null },
                json.optString("email").ifEmpty { null },
            )
        }.onFailure {
            Log.w(TAG, "Stored sign-in unreadable; signing out")
            runCatching { file.clear() }
        }.getOrNull()
        cached = tokens
        loaded = true
        return tokens
    }

    private fun save(context: Context, tokens: Tokens) {
        val json = JSONObject()
            .put("access", tokens.access).put("refresh", tokens.refresh).put("id", tokens.idToken)
            .put("expires", tokens.expiresAt).put("account", tokens.accountId).put("email", tokens.email)
        store(context).write(json)
        cached = tokens
        loaded = true
    }

    private fun randomToken(bytes: Int) = base64Url(ByteArray(bytes).also { SecureRandom().nextBytes(it) })

    private fun base64Url(data: ByteArray) =
        android.util.Base64.encodeToString(data, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
}
