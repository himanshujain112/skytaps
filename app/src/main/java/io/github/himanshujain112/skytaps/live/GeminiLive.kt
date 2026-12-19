package io.github.himanshujain112.skytaps.live

import io.github.himanshujain112.skytaps.chat.UserNotice
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.TimeUnit

internal class GeminiLive(
    private val apiKey: String,
    private val duplex: Boolean = false,
    private val onFailureCode: (Int?) -> Unit = {}
) : RealtimeEngine {
    override suspend fun run(audio: Flow<ByteArray>, frames: Flow<String>, events: RealtimeEvents) =
        stream(client, audio, frames, events)

    internal suspend fun stream(
        factory: WebSocket.Factory,
        audio: Flow<ByteArray>,
        frames: Flow<String>,
        events: RealtimeEvents
    ) {
        currentCoroutineContext().ensureActive()
        if (apiKey.isBlank() || apiKey.any { it !in '!'..'~' }) throw UserNotice(KEY_ERROR)
        try {
            val request = Request.Builder().url(if (duplex) GeminiDuplex.URL else ENDPOINT)
                .header("X-Goog-Api-Key", apiKey).build()
            coroutineScope {
                var connection = connect(factory, request)
                val active = java.util.concurrent.atomic.AtomicReference<WebSocket?>(connection.first)
                val seen = LinkedHashSet<String>()
                try {
                    events.ready()
                    ensureActive()
                    launch(Dispatchers.IO) {
                        audio.collect { bytes ->
                            ensureActive()
                            val socket = active.get() ?: return@collect
                            if (bytes.isEmpty()) return@collect
                            if (bytes.size > 32_000 || bytes.size % 2 != 0) throw UserNotice("Invalid microphone audio.")
                            val data = Base64.getEncoder().encodeToString(bytes)
                            if (duplex) socket.write("""{"event_type":"input.audio.append","data":"$data"}""")
                            else socket.write("""{"realtimeInput":{"audio":{"mimeType":"audio/pcm;rate=16000","data":"$data"}}}""")
                        }
                        if (!duplex) active.get()?.write("""{"realtimeInput":{"audioStreamEnd":true}}""")
                    }
                    launch(Dispatchers.IO) {
                        var lastFrame: Long? = null
                        frames.collect { jpeg ->
                            ensureActive()
                            val socket = active.get() ?: return@collect
                            val now = System.nanoTime()
                            if (lastFrame?.let { now - it < 1_000_000_000L } == true) return@collect
                            if (jpeg.isBlank() || jpeg.length > MAX_FRAME || socket.queueSize() > 64 * 1024) return@collect
                            val image = JSONObject().put("mimeType", "image/jpeg").put("data", jpeg)
                            if (duplex) socket.write(JSONObject().put("event_type", "input.video.append")
                                .put("mime_type", "image/jpeg").put("data", jpeg).toString())
                            else socket.write(JSONObject().put("realtimeInput", JSONObject().put("video", image)).toString())
                            lastFrame = now
                        }
                    }
                    var lastResume = 0L
                    while (isActive) {
                        val (socket, listener) = connection
                        var handle: String? = null
                        try {
                            coroutineScope {
                                val session = Session(this, socket, events, seen, duplex)
                                val codec = if (duplex) GeminiDuplex() else null
                                var draining = false
                                try {
                                    while (isActive) {
                                        val packet = listener.receive()
                                        if (codec != null) {
                                            when (packet.optString("event_type")) {
                                                "interaction.requires_reconnection" -> handle = listener.interaction
                                                "interaction.completed", "interaction.cancelled" -> throw UserNotice("Gemini session ended.")
                                                else -> codec.input(packet)?.let(session::accept)
                                            }
                                            continue
                                        }
                                        packet.optJSONObject("sessionResumptionUpdate")?.let { update ->
                                            handle = update.optString("newHandle").takeIf {
                                                update.optBoolean("resumable") && it.isNotBlank() && it != "null"
                                            }
                                        }
                                        if (packet.has("goAway")) draining = true
                                        session.accept(packet)
                                        if (draining && handle != null && !session.busy) break
                                    }
                                } finally {
                                    active.set(null)
                                    session.cancel()
                                }
                            }
                        } catch (failure: UserNotice) {
                            if (handle == null || listener.status !in recoverable && !(duplex && listener.status == 1000))
                                throw failure
                        }
                        ensureActive()
                        val token = handle ?: throw UserNotice(CONNECTION_ERROR)
                        val now = System.nanoTime()
                        if (lastResume != 0L && now - lastResume < 15_000_000_000L) throw UserNotice(CONNECTION_ERROR)
                        lastResume = now
                        events.reconnecting()
                        listener.dispose(socket, end = false)
                        // The capture jobs keep draining to avoid replaying old speech or frames.
                        connection = connect(factory, request, token)
                        active.set(connection.first)
                        events.resumed()
                    }
                } finally {
                    active.set(null)
                    connection.second.dispose(connection.first)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UserNotice) {
            throw e
        } catch (_: Exception) {
            throw UserNotice(CONNECTION_ERROR)
        }
    }

    // Only retry a transient server failure before setupComplete. A connected session may already
    // have acted on the phone, so never replay its audio or queued tools.
    private suspend fun connect(factory: WebSocket.Factory, request: Request, handle: String? = null): Pair<WebSocket, Listener> {
        for (attempt in 0..(if (handle == null) 1 else 0)) {
            val listener = Listener(onFailureCode, handle, duplex)
            val socket = factory.newWebSocket(request, listener)
            var ready = false
            try {
                val first = withTimeoutOrNull(12_000) { listener.receive() }
                    ?: throw UserNotice("Gemini Live timed out. Check your connection and try again.")
                if (duplex) {
                    if (first.optString("event_type") !in setOf("interaction.created", "interaction.connected"))
                        throw UserNotice(CONNECTION_ERROR)
                    listener.interaction = handle ?: first.optString("interaction_id").takeIf { it.isNotBlank() }
                } else if (first.optJSONObject("setupComplete") == null) throw UserNotice(CONNECTION_ERROR)
                currentCoroutineContext().ensureActive()
                ready = true
                return socket to listener
            } catch (error: UserNotice) {
                if (duplex || listener.status !in recoverable || listener.status == 1006 || attempt > 0 || handle != null) throw error
            } finally {
                if (!ready) listener.dispose(socket)
            }
            delay(1_000)
        }
        throw UserNotice("Gemini Live is unavailable. Try again later or choose Local controls.")
    }

    /** State and callbacks stay on the caller's dispatcher, including while a tool awaits approval. */
    private class Session(
        val scope: CoroutineScope,
        val socket: WebSocket,
        val events: RealtimeEvents,
        val seen: MutableSet<String>,
        val duplex: Boolean
    ) {
        private var input = ""
        private var output = ""
        private var speaking = false
        private var finish: Job? = null
        private val phoneLock = Mutex()
        private val calls = linkedMapOf<String, Job>()
        val busy get() = speaking || input.isNotBlank() || calls.values.any { it.isActive }

        fun cancel() {
            finish?.cancel()
            calls.values.toList().asReversed().forEach { it.cancel() }
        }

        fun accept(message: JSONObject) {
            scope.ensureActive()
            message.optJSONObject("toolCallCancellation")?.optJSONArray("ids")?.let { ids ->
                // Cancel waiters before unlocking the running action on Main.immediate.
                val cancelled = (0 until ids.length()).mapTo(mutableSetOf()) { ids.getString(it) }
                calls.keys.reversed().filter { it in cancelled }.forEach { calls[it]?.cancel() }
            }
            when (message.optJSONObject("voiceActivity")?.optString("type")) {
                "ACTIVITY_START" -> {
                    speaking = true
                    finish?.cancel()
                    events.speechStarted()
                }
                "ACTIVITY_END" -> {
                    speaking = false
                    finishInput()
                }
            }
            message.optJSONObject("serverContent")?.let { content ->
                val interrupted = content.optBoolean("interrupted")
                if (interrupted) {
                    cancel()
                    finish = null
                    input = ""
                    output = ""
                    events.interrupt()
                }
                content.optJSONObject("interimInputTranscription")?.let {
                    events.heard((input + it.optString("text")).takeLast(MAX_TEXT), false)
                }
                content.optJSONObject("inputTranscription")?.let {
                    input = (input + it.optString("text")).takeLast(MAX_TEXT)
                    if (it.optBoolean("finished")) {
                        speaking = false
                        finishInput()
                    }
                    else if (input.isNotBlank()) {
                        events.heard(input, false)
                        // Transcription can arrive after VAD or without an explicit end signal.
                        // Don't wait for the model to finish speaking to recognize a stop command.
                        if (!duplex && !speaking) {
                            finish?.cancel()
                            finish = scope.launch {
                                delay(650)
                                finish = null
                                finishInput()
                            }
                        }
                    }
                }
                if (!interrupted) {
                    if (!duplex && !speaking && (content.has("modelTurn") || content.has("outputTranscription") ||
                        content.optBoolean("turnComplete") || content.optBoolean("generationComplete") ||
                        content.optBoolean("waitingForInput"))) finishInput()
                    scope.ensureActive()
                    content.optJSONObject("outputTranscription")?.let {
                        output = (output + it.optString("text")).takeLast(MAX_TEXT)
                        if (output.isNotBlank()) events.reply(output)
                    }
                    content.optJSONObject("modelTurn")?.optJSONArray("parts")?.let { parts ->
                        for (i in 0 until parts.length()) {
                            val part = parts.getJSONObject(i)
                            if (part.optBoolean("thought")) continue
                            val blob = part.optJSONObject("inlineData") ?: continue
                            val type = blob.optString("mimeType").replace(" ", "")
                            if (type != "audio/pcm;rate=24000" && type != "audio/pcm") continue
                            val pcm = Base64.getDecoder().decode(blob.getString("data"))
                            if (pcm.size % 2 != 0) throw UserNotice(CONNECTION_ERROR)
                            if (pcm.isNotEmpty()) events.playback(pcm)
                        }
                    }
                }
                if (content.optBoolean("transcriptEnded")) {
                    output = ""
                    if (!busy) events.turnComplete()
                }
                if (content.optBoolean("turnComplete")) {
                    output = ""
                    if (!interrupted) events.turnComplete()
                }
            }
            message.optJSONObject("toolCall")?.optJSONArray("functionCalls")?.let { functions ->
                if (!duplex && !speaking) finishInput()
                scope.ensureActive()
                for (i in 0 until functions.length()) enqueue(functions.getJSONObject(i))
            }
        }

        private fun finishInput() {
            finish?.cancel()
            finish = null
            val text = input
            input = ""
            if (text.isNotBlank()) events.heard(text, true)
        }

        private fun enqueue(call: JSONObject) {
            // Only dedicated, complete toolCall messages can act on the phone.
            if (call.has("partialArgs") || call.optBoolean("willContinue")) return
            val id = call.getString("id")
            val name = call.getString("name")
            if (id.isBlank() || id in calls || !seen.add(id)) return
            if (seen.size > 512) seen.remove(seen.first())
            // Retain a bounded history to suppress duplicate delivery of completed calls.
            if (calls.size >= 128) calls.entries.firstOrNull { it.value.isCompleted }?.let { calls.remove(it.key) }
            if (calls.values.count { !it.isCompleted } >= 8) throw UserNotice("Too many pending Gemini actions.")
            calls[id] = scope.launch {
                phoneLock.withLock {
                    ensureActive()
                    val args = call.optJSONObject("args")
                    val response = JSONObject()
                    if (name != PhoneTool.NAME || args == null) {
                        response.put("error", "Invalid phone call.")
                    } else {
                        try {
                            val result = events.phone(args)
                            response.put("result", result.toJSONObjectOrNull() ?: result)
                        } catch (_: Exception) {
                            ensureActive()
                            response.put("error", "Phone action failed.")
                        }
                    }
                    ensureActive()
                    val result = JSONObject().put("id", id).put("name", name).put("response", response)
                    val tool = JSONObject().put("functionResponses", JSONArray().put(result))
                    if (duplex) socket.write(GeminiDuplex.result(id, name, response))
                    else socket.write(JSONObject().put("toolResponse", tool).toString())
                }
            }
        }
    }

    private class Listener(
        private val onFailureCode: (Int?) -> Unit, private val handle: String?, private val duplex: Boolean
    ) : WebSocketListener() {
        var interaction: String? = null
        val messages = Channel<JSONObject>(32)
        @Volatile private var disposed = false
        fun dispose(socket: WebSocket, end: Boolean = true) {
            if (disposed) return
            disposed = true
            messages.cancel()
            if (duplex && end && failure == null && socket.send("""{"event_type":"interaction.cancel"}""") &&
                socket.close(1000, null)) return
            socket.cancel()
        }
        @Volatile var status: Int? = null
            private set
        @Volatile private var failure: UserNotice? = null

        suspend fun receive(): JSONObject = messages.receive().also {
            // Never run queued actions from a disconnected session.
            failure?.let { throw it }
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!webSocket.send(if (duplex) GeminiDuplex.start(handle) else setup(handle))) fail()
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            if (bytes.size > MAX_MESSAGE) fail() else onMessage(webSocket, bytes.utf8())
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (text.length > MAX_MESSAGE) return fail()
            val message = try {
                JSONObject(text)
            } catch (_: JSONException) {
                return fail()
            }
            when {
                message.has("error") || message.optString("event_type") == "error" -> {
                    val error = message.optJSONObject("error") ?: message
                    fail(error.optInt("code"), error.optString("code") + " " + error.optString("status") + " " + error.optString("message"))
                }
                messages.trySend(message).isFailure -> fail()
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = fail(code, reason)
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = fail(code, reason)
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = fail(response?.code ?: 1006)

        private fun fail(code: Int? = null, reason: String = "") {
            if (failure != null || disposed) return
            // Never print a provider reason. It may contain account, key or input details.
            status = if (code in setOf(1011, 429, 0, null) && exhausted.containsMatchIn(reason)) 429 else code
            onFailureCode(status)
            val notice = UserNotice(when (status) {
                401, 403 -> KEY_ERROR
                429 -> "Gemini Live usage limit reached. Check the project quota in AI Studio before retrying."
                499, 1000 -> "Gemini Live session ended."
                1011 -> "Gemini Live is unavailable. Check quota in AI Studio or try again later."
                1007 -> "Gemini rejected the session settings. Check your model access in AI Studio."
                else -> CONNECTION_ERROR
            })
            failure = notice
            messages.close(notice)
        }
    }

    private companion object {
        const val ENDPOINT = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        const val KEY_ERROR = "Check your Gemini API key and access to Gemini Live."
        const val CONNECTION_ERROR = "Gemini Live disconnected. Try again."
        const val MAX_FRAME = 768 * 1024
        const val MAX_MESSAGE = 256 * 1024
        const val MAX_TEXT = 16_384
        val recoverable = setOf(1006, 1011, 500, 502, 503, 504)
        val exhausted = Regex("429|resource.exhausted|rate.limit|too.many.requests|quota", RegexOption.IGNORE_CASE)
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .pingInterval(15, TimeUnit.SECONDS)
            .build()
        fun setup(handle: String?) = JSONObject().put("setup", JSONObject().apply {
            put("model", "models/gemini-live-1")
            put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject().put("languageCode", "en-IN")))
            put("contextWindowCompression", JSONObject().put("slidingWindow", JSONObject()))
            put("sessionResumption", JSONObject().apply { if (handle != null) put("handle", handle) })
            put("inputAudioTranscription", JSONObject())
            put("outputAudioTranscription", JSONObject())
            val instructions = JSONObject().put("text", PhoneTool.instructions)
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(instructions)))
            val phone = JSONObject().put("name", PhoneTool.NAME).put("description", PhoneTool.description)
                .put("parametersJsonSchema", PhoneTool.schema()).put("behavior", "BLOCKING")
            put("tools", JSONArray().put(JSONObject().put("functionDeclarations", JSONArray().put(phone))))
        }).toString()

        fun String.toJSONObjectOrNull(): JSONObject? = if (startsWith('{')) {
            runCatching { JSONObject(this) }.getOrNull()
        } else null

        fun WebSocket.write(frame: String) {
            if (queueSize() + frame.length > 1024 * 1024 || !send(frame))
                throw UserNotice("Gemini Live couldn't keep up. Check your connection and try again.")
        }
    }
}
