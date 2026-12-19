package io.github.himanshujain112.skytaps.control

import java.text.Normalizer

/** Resolve launcher labels locally. Never send installed app names to a provider. */
internal data class AppName(val label: String, val packageName: String)

private val launcherAliases = mapOf(
    "com.android.chrome" to listOf("chrome", "google chrome", "chrome browser"),
    "com.instagram.android" to listOf("instagram", "insta gram", "insta"),
    "com.google.android.youtube" to listOf("youtube", "youtube app"),
    "com.android.vending" to listOf("play store", "google play", "google play store"),
    "com.google.android.apps.maps" to listOf("maps", "google maps"),
    "com.google.android.gm" to listOf("gmail", "google mail"),
    "com.google.android.googlequicksearchbox" to listOf("google", "google search"),
    "com.whatsapp" to listOf("whatsapp", "whats app")
)

private val separators = Regex("[^\\p{L}\\p{N}]+")
internal fun canonical(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase().replace(separators, " ").trim()

private fun compact(value: String) = canonical(value).replace(" ", "")

internal data class LaunchRequest(val name: String, val remaining: String)

// Preserve the user's second instruction when it is too open-ended for localSequence.
private val launchThen = Regex("""(?i)^(?:(?:hey )?nimbus[, ]+)?(?:(?:can|could|would) you )?(?:please )?(?:open|launch|start|go to) (.{1,80}?)(?:[,;.] +(?:and |then )?| +(?:and then|then|and) +)(.+)$""")

internal fun launchRequest(text: String): LaunchRequest? {
    val parts = launchThen.matchEntire(text.trim())?.groupValues ?: return null
    val tail = parts[2].trim()
    if (!isActionRequest(tail) && !canonical(tail).startsWith("check ")) return null
    return LaunchRequest(parts[1].trim(), tail)
}

/** Match whole words in a free-form instruction, including brand aliases. */
internal fun AppName.mentionedIn(speech: String): Boolean {
    val words = " ${canonical(speech)} "
    return (launcherAliases[packageName].orEmpty() + label).any {
        val name = canonical(it)
        name.length >= 2 && " $name " in words
    }
}

// Conservative speech-only fallback for short brand names with vowel and voicing errors.
// Never use this for UI taps, editable text, an exact match or competing apps.
private fun sound(name: String): String {
    if (name.length !in 5..12 || !name.all { it in 'a'..'z' }) return ""
    return name.replace("chr", "kr").replace("ph", "f").replace(Regex("[cgq]"), "k")
        .replace('b', 'p').replace('d', 't').replace('v', 'f')
        .replace(Regex("(?<!^)[aeiou]+"), "").replace(Regex("(.)\\1+"), "$1")
}

internal fun resolveApp(request: String, apps: List<AppName>, spoken: Boolean): AppName? {
    val input = canonical(request)
    if (input.isEmpty()) return null
    fun matches(query: String) = apps.filter { compact(it.label) == compact(query) }.distinctBy { it.packageName }
    val exact = matches(input)
    if (exact.isNotEmpty()) return exact.singleOrNull()
    val shortened = input.removePrefix("the ").removeSuffix(" for me").removeSuffix(" app").trim()
    if (shortened.isBlank()) return null
    val direct = matches(shortened)
    if (direct.isNotEmpty()) return direct.singleOrNull()
    val key = compact(shortened)
    val aliases = apps.filter { app -> launcherAliases[app.packageName]?.any { compact(it) == key } == true }
    if (aliases.isNotEmpty()) return aliases.distinctBy { it.packageName }.singleOrNull()
    if (!spoken || ' ' in shortened) return null
    val heard = sound(key)
    if (heard.length < 3) return null
    // Only consider known app names, never general phonetic guesses on arbitrary apps.
    return apps.filter { app ->
        launcherAliases[app.packageName].orEmpty().any { alias ->
            ' ' !in alias && kotlin.math.abs(alias.length - key.length) <= 2 &&
                alias.trimEnd('e').lastOrNull() == key.trimEnd('e').lastOrNull() && sound(alias) == heard
        }
    }.distinctBy { it.packageName }.singleOrNull()
}
