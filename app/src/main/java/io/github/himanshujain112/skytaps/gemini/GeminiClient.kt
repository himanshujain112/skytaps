package io.github.himanshujain112.skytaps.gemini

import android.content.Context
import io.github.himanshujain112.skytaps.GeminiVision
import io.github.himanshujain112.skytaps.chat.AccountFile
import io.github.himanshujain112.skytaps.chat.UserNotice
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val MODEL = "models/gemini-3.8-flash"
private const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/$MODEL"

class GeminiClient(context: Context) {
    private val file = AccountFile(context, "gemini.bin", "skytaps.gemini.v1")
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(45, TimeUnit.SECONDS).readTimeout(35, TimeUnit.SECONDS).build()
    private val lock = Mutex()
    private val available = MutableStateFlow(false)
    val configured: StateFlow<Boolean> = available.asStateFlow()

    init {
        CoroutineScope(Dispatchers.IO).launch {
            lock.withLock { available.value = runCatching { readKey() }.getOrNull() != null }
        }
    }

    private fun readKey() = (file.read().opt("key") as? String)?.takeIf { it.isNotBlank() }

    private suspend fun <T> withStorage(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: UserNotice) {
                throw e
            } catch (_: Exception) {
                throw UserNotice("Couldn’t access the Gemini key on this phone. Try again.")
            }
        }
    }

    suspend fun saveKey(key: String) = withStorage {
        val value = key.trim()
        // Check model access without generating content or transmitting any screen data.
        verifyGeminiModel(request(geminiRequest(value)))
        currentCoroutineContext().ensureActive()
        file.write(JSONObject().put("key", value))
        if (readKey() != value) throw UserNotice("Couldn’t save the Gemini API key. Try again.")
        available.value = true
    }

    suspend fun forgetKey() = withStorage {
        file.clear()
        if (readKey() != null) throw UserNotice("Couldn’t remove the Gemini API key. Try again.")
        available.value = false
    }

    suspend fun apiKey(): String = withStorage {
        readKey() ?: throw UserNotice("Add a Gemini API key in Settings first.")
    }

    suspend fun plan(body: JSONObject): String =
        geminiText(request(geminiRequest(apiKey(), body)))

    internal suspend fun visualStep(model: GeminiVision, goal: String, history: List<String>, jpeg: String) =
        request(computerRequest(apiKey(), model, goal, history, jpeg))

    private suspend fun request(req: Request): JSONObject = suspendCancellableCoroutine { result ->
        val call = http.newCall(req)
        result.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                result.resumeWithException(UserNotice("Couldn’t reach Gemini. Check your connection and try again."))
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val json = response.use {
                        if (!it.isSuccessful) throw UserNotice(when (it.code) {
                            400, 401, 403 -> "Gemini denied access. Check your API key and its restrictions."
                            404 -> "The Gemini model is unavailable for this key."
                            429 -> "Gemini usage limit reached. Try again later."
                            else -> "Gemini couldn’t complete the request. Try again later."
                        })
                        val source = it.body?.source() ?: invalidResponse()
                        if (source.request(1024L * 1024)) invalidResponse()
                        val parser = JSONTokener(source.readUtf8())
                        val body = parser.nextValue() as? JSONObject ?: invalidResponse()
                        if (parser.nextClean() != '\u0000') invalidResponse()
                        body
                    }
                    result.resume(json)
                } catch (e: UserNotice) {
                    result.resumeWithException(e)
                } catch (_: Exception) {
                    result.resumeWithException(UserNotice("Couldn’t read Gemini’s response. Try again."))
                }
            }
        })
    }
}

internal fun geminiRequest(key: String, body: JSONObject? = null): Request {
    if (key.isEmpty() || key.any { it !in '!'..'~' }) throw UserNotice("Enter a valid Gemini API key.")
    val request = Request.Builder().header("X-goog-api-key", key)
    if (body == null) return request.url(ENDPOINT).build()

    fun content(text: String) = JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))
    val input = body.getJSONArray("input").getJSONObject(0).getString("content")
    val schema = JSONObject("""{
        "type":"object", "required":["action"], "additionalProperties":false,
        "properties":{"action":{"type":"string"},"target":{"type":"integer"},"text":{"type":"string"},"sensitive":{"type":"boolean"}}
    }""")
    val format = JSONObject().put("mimeType", "APPLICATION_JSON").put("schema", schema)
    val config = JSONObject().put("responseFormat", JSONObject().put("text", format))
        .put("thinkingConfig", JSONObject().put("thinkingLevel", "LOW"))
        .put("maxOutputTokens", 2048)
    val payload = JSONObject().put("systemInstruction", content(body.getString("instructions")))
        .put("contents", JSONArray().put(content(input).put("role", "user")))
        .put("generationConfig", config)
    return request.url("$ENDPOINT:generateContent")
        .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
}

internal fun verifyGeminiModel(json: JSONObject) {
    val methods = json.optJSONArray("supportedGenerationMethods") ?: invalidResponse()
    if (json.opt("name") != MODEL || (0 until methods.length()).none { methods.opt(it) == "generateContent" })
        throw UserNotice("Gemini Flash is unavailable for this key.")
}

private fun invalidResponse(): Nothing = throw UserNotice("Gemini returned an unexpected response. Nothing was run.")

internal fun geminiText(json: JSONObject): String {
    if (json.has("error") || json.optJSONObject("promptFeedback")?.has("blockReason") == true)
        invalidResponse()
    val candidates = json.optJSONArray("candidates") ?: invalidResponse()
    if (candidates.length() != 1) invalidResponse()
    val candidate = candidates.optJSONObject(0) ?: invalidResponse()
    if (candidate.opt("finishReason") != "STOP") invalidResponse()
    candidate.optJSONArray("safetyRatings")?.let { ratings ->
        if ((0 until ratings.length()).any { ratings.optJSONObject(it)?.optBoolean("blocked") == true })
            invalidResponse()
    }
    val content = candidate.optJSONObject("content") ?: invalidResponse()
    if (content.has("role") && content.opt("role") != "model") invalidResponse()
    val parts = content.optJSONArray("parts") ?: invalidResponse()
    var answer: String? = null
    for (i in 0 until parts.length()) {
        val part = parts.optJSONObject(i) ?: invalidResponse()
        if (part.opt("thought") == true) continue
        if (part.has("thought") && part.opt("thought") != false) invalidResponse()
        if (answer != null || part.has("functionCall") || part.has("executableCode")) invalidResponse()
        answer = part.opt("text") as? String ?: invalidResponse()
    }
    return answer?.takeIf { it.isNotBlank() } ?: invalidResponse()
}
