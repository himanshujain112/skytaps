package io.github.himanshujain112.skytaps

import android.content.Context
import androidx.core.content.edit
import io.github.himanshujain112.skytaps.chat.UserNotice
import io.github.himanshujain112.skytaps.live.ListeningService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class Provider(val title: String) {
    LOCAL("Local"), OPENAI("OpenAI"), GEMINI("Gemini");

    val usesApiKey get() = this == OPENAI || this == GEMINI
    val streamsAudio get() = this == OPENAI || this == GEMINI
}

enum class GeminiVoice(val title: String) {
    LIVE("Gemini Live"), DUPLEX("Gemini Live Duplex")
}

enum class GeminiVision(val title: String, val model: String?) {
    CONTROLS("Live tools only", null),
    FLASH("Computer Use · Flash", "gemini-3.8-flash"),
    LITE("Computer Use · Flash-Lite", "gemini-3.5-flash-lite")
}

enum class OpenAiVoice(val title: String, val model: String) {
    REALTIME("GPT Realtime", "gpt-realtime-2.1"), LIVE("GPT-Live 1.2", "gpt-live-1.2")
}

/** The user's explicit choice is the only provider a task is allowed to contact. */
class Planner(private val app: Skytaps) {
    private val preferences = app.getSharedPreferences("provider", Context.MODE_PRIVATE)
    private val voice = MutableStateFlow(
        OpenAiVoice.entries.firstOrNull { it.name == preferences.getString("voice", null) } ?: OpenAiVoice.REALTIME
    )
    val openAiVoice = voice.asStateFlow()
    private val gemini = MutableStateFlow(
        GeminiVoice.entries.firstOrNull { it.name == preferences.getString("gemini-voice", null) } ?: GeminiVoice.LIVE
    )
    val geminiVoice = gemini.asStateFlow()
    private fun initialMode(): Mode {
        val provider = preferences.getString("provider", null)
        val saved = if (provider != null || preferences.contains("skydive")) {
            Mode.restore(provider, voice.value, preferences.getString("gemini-voice", null),
                preferences.getBoolean("skydive", false))
        } else null
        val setupComplete = app.getSharedPreferences("setup", Context.MODE_PRIVATE).getBoolean("complete", false)
        return Mode.initial(saved, setupComplete)
    }

    private val currentMode = MutableStateFlow(initialMode())
    val mode = currentMode.asStateFlow()
    private val selection = MutableStateFlow(currentMode.value.provider)
    val selected = selection.asStateFlow()
    private val speech = MutableStateFlow(preferences.getBoolean("gemini-speak", false))
    val geminiSpeak = speech.asStateFlow()
    private val vision = MutableStateFlow(GeminiVision.entries.firstOrNull {
        it.name == preferences.getString("gemini-vision", null)
    } ?: GeminiVision.CONTROLS)
    val geminiVision = vision.asStateFlow()

    fun speak(value: Boolean) {
        preferences.edit { putBoolean("gemini-speak", value) }
        speech.value = value
    }

    fun chooseVision(value: GeminiVision) {
        if (value != vision.value) ListeningService.stop()
        preferences.edit { putString("gemini-vision", value.name) }
        vision.value = value
    }

    fun visualModel(): GeminiVision = if (selection.value == Provider.GEMINI && images.value &&
        explained()) vision.value else GeminiVision.CONTROLS
    private val visuals = MutableStateFlow(allowedImages())
    val images = visuals.asStateFlow()

    private fun profileId() = when (selection.value) {
        Provider.OPENAI -> voice.value.model
        Provider.GEMINI -> when (gemini.value) {
            GeminiVoice.DUPLEX -> "gemini-duplex"
            GeminiVoice.LIVE -> Provider.GEMINI.name
        }
        else -> selection.value.name
    }
    private fun allowedImages() = preferences.getBoolean("images-${profileId()}", false) &&
        (selection.value == Provider.GEMINI ||
            selection.value == Provider.OPENAI && voice.value == OpenAiVoice.REALTIME)

    fun shareImages(value: Boolean) {
        if (value != images.value) ListeningService.stop()
        preferences.edit { putBoolean("images-${profileId()}", value) }
        visuals.value = allowedImages()
    }

    // A new provider or an expansion of the shared data needs a separate introduction.
    private fun consentKey(): String {
        val base = "voice-consent-v2-${profileId()}-${visuals.value}"
        return if (selection.value == Provider.GEMINI)
            "$base-resume-${if (visuals.value) vision.value.name else "audio"}" else base
    }
    fun explained() = preferences.getBoolean(consentKey(), false)
    fun rememberExplanation() = preferences.edit { putBoolean(consentKey(), true) }

    fun rememberMode() {
        val value = currentMode.value
        preferences.edit {
            putString("provider", value.provider.name)
            putBoolean("skydive", value == Mode.SKYDIVE)
            value.openAi?.let { putString("voice", it.name) }
            value.gemini?.let { putString("gemini-voice", it.name) }
        }
    }

    fun select(value: Mode) {
        if (currentMode.value == value) return
        if (value !in Mode.available) return
        ListeningService.stop()
        value.openAi?.let { voice.value = it }
        value.gemini?.let { gemini.value = it }
        selection.value = value.provider
        visuals.value = allowedImages()
        currentMode.value = value
        rememberMode()
    }

    suspend fun plan(provider: Provider, body: JSONObject): String {
        if (provider != selection.value) throw UserNotice("Provider changed. Try the command again.")
        return when (provider) {
            Provider.LOCAL -> throw UserNotice("Try “Open Clock”, “Scroll down” or “Tap” followed by a label. Connect a provider for other tasks.")
            Provider.OPENAI -> app.chat.planWithKey(body)
            Provider.GEMINI -> app.gemini.plan(body)
        }
    }
}
