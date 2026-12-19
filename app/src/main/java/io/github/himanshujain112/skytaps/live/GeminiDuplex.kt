package io.github.himanshujain112.skytaps.live

import org.json.JSONArray
import org.json.JSONObject

/** Codec for Live Interactions. Keep one request executor for both Gemini audio transports. */
internal class GeminiDuplex {
    private val transcripts = mutableMapOf<String, Transcript>()
    private class Transcript(val user: Boolean, var started: Boolean = false)

    fun input(event: JSONObject): JSONObject? {
        val id = event.optString("transcript_id")
        fun content(body: JSONObject) = JSONObject().put("serverContent", body)
        return when (event.optString("event_type")) {
            "output.transcript.start" -> {
                if (id.isNotBlank() && transcripts.size < 12)
                    transcripts[id] = Transcript(event.optString("source") == "user")
                null
            }
            "output.transcript.delta" -> {
                val track = transcripts[id] ?: return null
                val text = event.optString("text").takeIf { it.isNotEmpty() } ?: return null
                val interim = event.optString("transcription_type") == "interim"
                if (!track.user && interim) return null
                val key = when {
                    !track.user -> "outputTranscription"
                    interim -> "interimInputTranscription"
                    else -> "inputTranscription"
                }
                val part = JSONObject().put(key, JSONObject().put("text", text))
                // Duplex doesn't emit output.interrupted. A user transcript starts a new command.
                if (track.user && !track.started) part.put("interrupted", true)
                track.started = true
                content(part)
            }
            "output.transcript.stop" -> {
                val track = transcripts.remove(id) ?: return null
                if (track.user) content(JSONObject().put("inputTranscription", JSONObject().put("finished", true)))
                else content(JSONObject().put("transcriptEnded", true))
            }
            "function_call" -> {
                val callId = event.optString("call_id").takeIf(String::isNotBlank) ?: return null
                val call = JSONObject().put("id", callId).put("name", event.optString("name"))
                    .put("args", event.optJSONObject("arguments"))
                JSONObject().put("toolCall", JSONObject().put("functionCalls", JSONArray().put(call)))
            }
            "output.audio.append" -> {
                val audio = JSONObject().put("mimeType", "audio/pcm;rate=24000").put("data", event.optString("data"))
                content(JSONObject().put("modelTurn", JSONObject().put("parts", JSONArray().put(JSONObject().put("inlineData", audio)))))
            }
            else -> null
        }
    }

    companion object {
        const val URL = "wss://generativelanguage.googleapis.com/v1beta/interactions/live"
        fun start(id: String?): String {
            if (id != null) return JSONObject().put("event_type", "interaction.connect").put("id", id).toString()
            val function = JSONObject().put("type", "function").put("name", PhoneTool.NAME)
                .put("description", PhoneTool.description).put("parameters", PhoneTool.schema())
            val config = JSONObject().put("thinking_level", "low")
                .put("speech_config", JSONArray().put(JSONObject().put("voice", "Fola").put("language", "en-US")))
                .put("audio_config", JSONObject().put("input_stream", "audio/pcm;rate=16000"))
            return JSONObject().put("event_type", "interaction.create").put("model", "gemini-live-duplex-1")
                .put("store", false).put("system_instruction", PhoneTool.instructions)
                .put("generation_config", config).put("tools", JSONArray().put(function)).toString()
        }

        fun result(id: String, name: String, response: JSONObject): String {
            val body = response.optJSONObject("result") ?: response
            return JSONObject().put("event_type", "function_result").put("call_id", id).put("name", name)
                .put("is_error", body.has("error")).put("result", body).toString()
        }
    }
}
