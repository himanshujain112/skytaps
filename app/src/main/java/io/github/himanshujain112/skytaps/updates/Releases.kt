package io.github.himanshujain112.skytaps.updates

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject

internal const val REPOSITORY = "https://github.com/himanshujain112/skytaps"
private const val LATEST = "https://api.github.com/repos/himanshujain112/skytaps/releases/latest"
private val stableTag = Regex("""v([0-9]+)\.([0-9]+)\.([0-9]+)""")
private val http by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(10, TimeUnit.SECONDS).build()
}

internal sealed interface UpdateResult {
    data class Available(val tag: String) : UpdateResult {
        val url get() = "$REPOSITORY/releases/tag/$tag"
    }
    data object Current : UpdateResult
    data object NoRelease : UpdateResult
    data object Failed : UpdateResult
}

internal fun dueForCheck(now: Long, last: Long) =
    last <= 0 || last > now || now - last >= TimeUnit.DAYS.toMillis(1)

internal fun releaseStatus(current: String, release: JSONObject): UpdateResult {
    if (release.optBoolean("draft", true) || release.optBoolean("prerelease", true)) return UpdateResult.NoRelease
    val tag = release.optString("tag_name")
    val assets = release.optJSONArray("assets") ?: return UpdateResult.NoRelease
    val apk = (0 until assets.length()).any { index ->
        val item = assets.optJSONObject(index) ?: return@any false
        item.optString("name") == "Skytaps-$tag.apk" && item.optString("state") == "uploaded" &&
            item.optLong("size", 0) > 0
    }
    return if (apk) compareRelease(current, tag) else UpdateResult.NoRelease
}

// Compare cached tags again after an install, even when the next network check isn't due.
internal fun compareRelease(current: String, tag: String): UpdateResult {
    val next = stableTag.matchEntire(tag) ?: return UpdateResult.NoRelease
    val installed = stableTag.matchEntire("v" + current.removePrefix("v").substringBefore('-').substringBefore('+'))
        ?: return UpdateResult.Failed
    for (part in 1..3) {
        val a = next.groupValues[part].toLongOrNull() ?: return UpdateResult.Failed
        val b = installed.groupValues[part].toLongOrNull() ?: return UpdateResult.Failed
        if (a != b) return if (a > b) UpdateResult.Available(tag) else UpdateResult.Current
    }
    return if ('-' in current) UpdateResult.Available(tag) else UpdateResult.Current
}

internal suspend fun checkRelease(current: String): UpdateResult = withContext(Dispatchers.IO) {
    val request = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json")
        .header("User-Agent", "Skytaps-Android").build()
    try {
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return@withContext UpdateResult.NoRelease
            if (!response.isSuccessful) return@withContext UpdateResult.Failed
            val source = response.body?.source() ?: return@withContext UpdateResult.Failed
            if (source.request(512L * 1024)) return@withContext UpdateResult.Failed
            releaseStatus(current, JSONObject(source.readUtf8()))
        }
    } catch (_: IOException) {
        UpdateResult.Failed
    } catch (_: JSONException) {
        UpdateResult.Failed
    }
}
