package io.github.himanshujain112.skytaps.control

import org.json.JSONArray

/** Keep the decoder's limited search vocabulary separate from general speech and dictation. */
internal class SpeechHints(private val apps: List<AppName>) {
    private val labels = apps.asSequence().map { canonical(it.label) }
        .filter { it.length in 2..36 && it.matches(Regex("[a-z ]+")) }
        .distinct().sorted().take(140).toList()
    private val vocabulary = listOf(
        "clock", "chrome", "google chrome", "phone", "google maps", "google", "play store", "youtube",
        "you tube", "photos", "you tube music", "messages", "mail", "drive", "calculator", "camera",
        "settings", "whats app", "instagram", "sheets", "files", "contacts", "calendar", "maps",
        "google pay", "assistant", "news", "accounts", "bluetooth", "videos", "music", "downloads",
        "browser", "gallery", "notes", "alarm", "search", "timer", "stopwatch", "start", "add"
    )
    private val commands = listOf(
        "go home", "go back", "show recent apps", "scroll up", "scroll down", "swipe up", "swipe down",
        "tap on", "click on", "open", "launch", "tap", "press", "search for", "stop", "stop listening",
        "cancel", "type", "play", "please", "and tap", "then tap", "and then tap", "and search for",
        "open a new tab", "new tab", "open it", "take a screenshot", "take a screen shot", "capture the screen",
        "click a photo", "click a photo in camera", "take a photo", "take a picture", "click a picture",
        "open camera and take a photo", "open camera and click a photo", "open camera and click a picture",
        "click a pic", "snap a photo", "open the first chat", "play the video", "[unk]"
    )

    val grammar: String by lazy {
        val targets = (vocabulary + labels).distinct()
        JSONArray(commands + listOf("open", "launch", "tap", "tap on").flatMap { verb ->
            targets.map { "$verb $it" }
        }).toString()
    }

    // Android's recognizer may use a server. Only supply installed apps to its on-device variant.
    fun phrases(onDevice: Boolean) = ArrayList(
        (commands.dropLast(1) + (if (onDevice) labels else emptyList()).plus(vocabulary)
            .distinct().map { "open $it" }).take(120)
    )

    // Use independent full-vocabulary hypotheses to corroborate the short-command decoder.
    // Never replace dictation, a request to cancel, or a deletion with a camera action.
    fun choose(alternatives: List<String>, biased: String, confidence: Double): String {
        val first = alternatives.firstOrNull().orEmpty()
        val words = canonical(first)
        val hint = biased.removePrefix("[unk] ")
        if (confidence >= .9 && deviceCommand(hint) == Step(Kind.CAPTURE) && words.isNotBlank() &&
            !Regex("""\b(type|enter|search|send|post|no|not|don|dont|never|cancel|stop|delete|remove|discard|explain)\b""")
                .containsMatchIn(words)) {
            val explicit = alternatives.any { deviceCommand(it) == Step(Kind.CAPTURE) }
            val subject = Regex("""\b(photo|picture|camera|pic)\b""").containsMatchIn(words)
            val spokenShot = Regex("""\band (?:click|take|snap) (?:a )?(?:photo|picture|pic)$""").containsMatchIn(words)
            val openingCamera = words.startsWith("open ") && subject && words.split(' ').size >= 5 &&
                "camera" in hint && " and " in hint
            val shortRequest = words.split(' ').size <= 3 && localCommand(words) == null && "camera" !in hint
            if (spokenShot || explicit && (openingCamera || shortRequest)) return hint
        }
        return choose(first, biased, confidence)
    }

    fun choose(free: String, biased: String, confidence: Double): String {
        val plain = canonical(free)
        if (plain.isBlank() || biased.isBlank() || "[unk]" in biased || confidence < .70) return free
        val raw = localCommand(plain)
        val hint = localCommand(biased)
        if (plain in setOf("stop", "stop listening", "cancel", "cancel task", "end session")) return free
        if (raw?.kind in setOf(Kind.TYPE, Kind.SEARCH) || raw?.kind in deviceKinds) return free
        // Require evidence in both decoders. Never infer a capture from a bare app name or dictation.
        if (confidence >= .9 && hint?.kind == Kind.SCREENSHOT &&
            plain.matches(Regex("""(?:take|capture|save|grab|click|snap) (?:a )?screen (?:short|shut|shots?)"""))) return biased
        if (confidence >= .9 && hint?.kind == Kind.CAPTURE && hint.text.isEmpty()) {
            val parts = plain.split(' ')
            val action = parts.first() in setOf("take", "click", "snap", "capture")
            val camera = "camera" in parts
            val photo = parts.any { it in setOf("photo", "picture", "pic", "pick") }
            val negation = parts.any { it in setOf("no", "not", "don", "dont", "never", "cancel", "stop") }
            // Vosk can hear “photo” as “vote” in “click a photo in camera”.
            val likelyPhoto = camera && "camera" in biased && parts.take(3) == listOf("click", "a", "vote")
            if (!negation && parts.size in 2..7 && (action && (photo || likelyPhoto) ||
                    camera && photo && "click" in parts)) return biased
        }
        if (" and " in plain || " then " in plain) {
            // Only repair two clearly spoken actions with the same app and a harmless tab name.
            val parts = plain.split(Regex(" (?:and then|and|then) "), limit = 2)
            val steps = localSequence(biased) ?: return free
            val launch = localCommand(parts.first()) ?: return free
            if (confidence >= .85 && steps.size == 2 && launch.kind == Kind.OPEN &&
                steps.first().kind == Kind.OPEN && steps.last().kind == Kind.TAP &&
                steps.last().text in setOf("alarm", "timer", "stopwatch") &&
                parts.last().substringBefore(' ') in setOf("tap", "tab", "top") &&
                parts.last().split(' ').size in 2..3 &&
                resolveApp(launch.text, apps, false)?.let { it == resolveApp(steps.first().text, apps, false) } == true)
                return biased
            return free
        }
        if (plain.split(" ").size > 5) return free
        if (raw == null && confidence >= .9 && plain.split(' ').size in 1..2 &&
            biased in setOf("go back", "go home", "show recent apps")) return biased
        if (hint?.kind == Kind.OPEN && raw?.kind == Kind.OPEN) {
            val exact = resolveApp(raw.text, apps, false)
            if (exact != null) return free
            val target = resolveApp(hint.text, apps, false)
            if (target != null && raw.text.length <= hint.text.length + 6) return "open ${target.label}"
        }
        if (hint?.kind == Kind.TAP && (plain.startsWith("top ") || plain == hint.text && confidence >= .95)
            && hint.text in vocabulary) return biased
        if (hint?.kind in setOf(Kind.UP, Kind.DOWN) && confidence >= .88 && plain.split(' ').size == 2 && raw == null)
            return biased
        if (biased == "stop listening" || biased == "cancel") return biased
        return free
    }

    /** A user can still edit the draft. Never replace an exact installed app with a guess. */
    fun draft(alternatives: List<String>): String? {
        val primary = alternatives.firstOrNull { it.isNotBlank() } ?: return null
        if ((localSequence(primary)?.size ?: 0) > 1) return primary
        val command = localCommand(primary) ?: return primary
        if (command.kind != Kind.OPEN) return primary
        val candidates = alternatives.mapNotNull { localCommand(it)?.takeIf { s -> s.kind == Kind.OPEN } }
        val exact = candidates.firstNotNullOfOrNull { resolveApp(it.text, apps, false) }
        val target = exact ?: resolveApp(command.text, apps, true)
        return if (target == null) primary else "Open ${target.label}"
    }
}
