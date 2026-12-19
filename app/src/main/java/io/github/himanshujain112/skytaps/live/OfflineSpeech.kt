package io.github.himanshujain112.skytaps.live

import android.content.Context
import io.github.himanshujain112.skytaps.chat.UserNotice
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.LibVosk
import io.github.himanshujain112.skytaps.control.SpeechHints
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

internal const val SAMPLE_RATE = 16_000
private const val NAME = "vosk-model-small-en-us-0.15"
private const val SIZE = 41_205_931L
private const val SHA256 = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"

class OfflineSpeech(context: Context) {
    private val folder = File(context.noBackupFilesDir, NAME)
    private val installed = MutableStateFlow(File(folder, "am/final.mdl").isFile)
    val available = installed.asStateFlow()
    private val lock = Mutex()

    suspend fun download(progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (installed.value) return@withLock
            val staging = File(folder.parentFile, "speech-staging")
            val archive = File(folder.parentFile, "speech.zip")
            val client = OkHttpClient.Builder().callTimeout(4, TimeUnit.MINUTES)
                .readTimeout(25, TimeUnit.SECONDS).followSslRedirects(false).build()
            val call = client.newCall(Request.Builder().url("https://alphacephei.com/vosk/models/$NAME.zip").build())
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                call.execute().use { response ->
                    if (!response.isSuccessful) throw IOException()
                    val input = response.body?.byteStream() ?: throw IOException()
                    archive.outputStream().buffered().use { out ->
                        val data = ByteArray(64 * 1024)
                        var total = 0L
                        var reported = 0
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(data)
                            if (n == -1) break
                            total += n
                            require(total <= SIZE)
                            digest.update(data, 0, n)
                            out.write(data, 0, n)
                            val percent = (total * 99 / SIZE).toInt()
                            if (reported != percent) {
                                reported = percent
                                withContext(Dispatchers.Main) { progress(percent) }
                            }
                        }
                        require(total == SIZE)
                    }
                }
                require(digest.digest().joinToString("") { "%02x".format(it) } == SHA256)
                staging.deleteRecursively()
                staging.mkdirs()
                val root = staging.canonicalPath + File.separator
                ZipInputStream(archive.inputStream().buffered()).use { zip ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val entry = zip.nextEntry ?: break
                        require(entry.name.startsWith("$NAME/"))
                        if (entry.isDirectory) continue
                        val file = File(staging, entry.name.removePrefix("$NAME/"))
                        require(file.canonicalPath.startsWith(root))
                        file.parentFile?.mkdirs()
                        file.outputStream().use { zip.copyTo(it) }
                    }
                }
                require(File(staging, "am/final.mdl").isFile)
                if (folder.exists()) folder.deleteRecursively()
                check(staging.renameTo(folder))
                installed.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                throw UserNotice("Couldn’t install the English speech model. Check your network and storage, then try again.")
            } finally {
                call.cancel()
                staging.deleteRecursively()
                archive.delete()
            }
        }
    }

    internal suspend fun run(pcm: Flow<ByteArray>, hints: SpeechHints, onReady: () -> Unit, onTranscript: (String, Boolean) -> Unit) =
        withContext(Dispatchers.Default) {
            if (!installed.value) throw UserNotice("Download offline speech in Skytaps first.")
            // Vosk can print an entire dynamic vocabulary at its default log level.
            LibVosk.vosk_set_log_level(-2)
            Model(folder.path).use { model ->
                Recognizer(model, SAMPLE_RATE.toFloat()).use { decoder ->
                    decoder.setMaxAlternatives(6)
                    decoder.setEndpointerDelays(5f, 0.36f, 18f)
                    Recognizer(model, SAMPLE_RATE.toFloat(), hints.grammar).use { command ->
                        // Both decoders see the same samples. Only the open decoder sets the boundary.
                        command.setWords(true)
                        command.setEndpointerDelays(30f, 25f, 30f)
                        withContext(Dispatchers.Main) { onReady() }
                        var partial = ""
                        pcm.collect { block ->
                            currentCoroutineContext().ensureActive()
                            command.acceptWaveForm(block, block.size)
                            val final = decoder.acceptWaveForm(block, block.size)
                            val text = if (final) {
                                val result = JSONObject(decoder.result)
                                val free = result.optJSONArray("alternatives")?.let { choices ->
                                    List(choices.length()) { choices.getJSONObject(it).optString("text") }
                                        .filter(String::isNotBlank)
                                }.orEmpty().ifEmpty { listOf(result.optString("text")) }
                                val candidate = JSONObject(command.finalResult)
                                val words = candidate.optJSONArray("result")
                                val score = if (words == null || words.length() == 0) 0.0
                                    else (0 until words.length()).map { words.getJSONObject(it).optDouble("conf", 0.0) }.average()
                                hints.choose(free, candidate.optString("text"), score)
                            } else JSONObject(decoder.partialResult).optString("partial")
                            if (final || text != partial) {
                                partial = if (final) "" else text
                                withContext(Dispatchers.Main) { onTranscript(text, final) }
                            }
                        }
                    }
                }
            }
        }
}
