package io.github.himanshujain112.skytaps.control

import android.app.KeyguardManager
import android.os.PowerManager
import android.os.SystemClock
import io.github.himanshujain112.skytaps.chat.UserNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** A single, short-lived reference. New attempts invalidate older photos, even on cancellation. */
internal class RecentPhoto<T : Any>(private val clock: () -> Long) {
    private var value: T? = null
    private var expires = 0L

    fun remember(photo: T) {
        value = photo
        expires = clock() + 120_000
    }

    fun get(): T? {
        if (clock() >= expires) clear()
        return value
    }

    fun clear() {
        value = null
        expires = 0
    }
}

/** Called from PhoneService on main. Only the service's on-device review can authorize deleteRecent. */
internal class PhotoSession(private val service: PhoneService) {
    private val recent = RecentPhoto<SavedPhoto>(SystemClock::elapsedRealtime)
    private val store = PhotoStore(service)
    private var operation: Job? = null
    private var inCamera = false
    val capturing: Boolean get() = inCamera

    fun clear() {
        recent.clear()
        operation?.cancel()
    }

    fun hasRecent(): Boolean {
        if (!unlocked()) recent.clear()
        return recent.get() != null
    }

    suspend fun capture(guard: () -> Unit, useCurrentCamera: Boolean): String = withContext(Dispatchers.Main.immediate) {
        if (operation != null) throw UserNotice("A photo request is already in progress.")
        recent.clear()
        operation = coroutineContext.job
        inCamera = true
        var output: File? = null
        try {
            val checkCapture = { checkActive(guard) }
            checkCapture()
            if (useCurrentCamera && service.pressActiveCameraShutter(checkCapture))
                return@withContext "Camera shutter pressed."
            val file = File(service.cacheDir, "capture/Skytaps_${UUID.randomUUID()}.jpg")
            file.parentFile?.mkdirs()
            check(file.createNewFile())
            output = file
            service.takePhoto(file, checkCapture)
            checkCapture()
            val saved = withContext(Dispatchers.IO) { store.save(file) }
            checkCapture()
            recent.remember(saved)
            "Photo taken and saved in Pictures/Skytaps."
        } catch (error: CancellationException) {
            throw error
        } catch (notice: UserNotice) {
            throw notice
        } catch (_: Exception) {
            throw UserNotice("I couldn’t verify a new camera photo. I won’t delete anything.")
        } finally {
            output?.delete()
            inCamera = false
            operation = null
        }
    }

    suspend fun deleteRecent(guard: () -> Unit): String = withContext(Dispatchers.Main.immediate) {
        if (operation != null) throw UserNotice("A photo request is already in progress.")
        operation = coroutineContext.job
        try {
            val photo = recent.get() ?: throw UserNotice("I don’t have a recent photo from this session.")
            checkActive(guard)
            val deleted = withContext(Dispatchers.IO) {
                store.delete(photo) {
                    withContext(Dispatchers.Main.immediate) {
                        checkActive(guard)
                        if (recent.get() !== photo) throw UserNotice("The photo reference expired.")
                    }
                    currentCoroutineContext().ensureActive()
                    if (!unlocked()) throw UserNotice("The phone locked. I stopped.")
                }
            }
            if (!deleted) throw UserNotice("I couldn’t verify deletion of that exact photo.")
            "Deleted the photo I just took."
        } catch (error: CancellationException) {
            throw error
        } catch (notice: UserNotice) {
            throw notice
        } catch (_: Exception) {
            throw UserNotice("I couldn’t verify deletion of that exact photo.")
        } finally {
            recent.clear()
            operation = null
        }
    }

    private fun checkActive(guard: () -> Unit) {
        checkNotNull(operation).ensureActive()
        guard()
        if (!unlocked()) throw UserNotice("The phone locked. I stopped.")
    }

    private fun unlocked() = service.getSystemService(PowerManager::class.java).isInteractive &&
        !service.getSystemService(KeyguardManager::class.java).isKeyguardLocked
}
