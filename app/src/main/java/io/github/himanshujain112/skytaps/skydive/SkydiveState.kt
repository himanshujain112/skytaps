// SPDX-License-Identifier: AGPL-3.0-or-later
// MobileRun Portal, Copyright (C) 2025 Niels Schmidt and contributors.
// Modified for Skytaps by Skytaps contributors on 2026-12-19. See NOTICE.md.

package io.github.himanshujain112.skytaps.skydive

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArraySet

/** What Skydive is doing right now, for the card, tile and notification. Listeners run on the main thread. */
internal object SkydiveState {
    sealed class Phase {
        object Idle : Phase()
        object Connecting : Phase()
        data class Live(val muted: Boolean) : Phase()
        data class Ended(val message: String, val accessDenied: Boolean) : Phase()
    }

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(Phase) -> Unit>()
    private val phaseFlow = MutableStateFlow<Phase>(Phase.Idle)
    private val signingInFlow = MutableStateFlow(false)

    val phaseChanges: StateFlow<Phase> = phaseFlow.asStateFlow()
    val signingInChanges: StateFlow<Boolean> = signingInFlow.asStateFlow()

    var phase: Phase
        get() = phaseFlow.value
        private set(value) {
            phaseFlow.value = value
        }

    val running get() = phase is Phase.Connecting || phase is Phase.Live

    /** A ChatGPT sign-in is waiting for the browser or exchanging its code; outlives any one screen. */
    val signingIn: Boolean get() = signingInFlow.value

    fun setSigningIn(value: Boolean) {
        signingInFlow.value = value
        main.post { listeners.forEach { it(phase) } }
    }

    fun set(next: Phase) {
        phase = next
        main.post { listeners.forEach { it(next) } }
    }

    fun observe(listener: (Phase) -> Unit) {
        listeners += listener
        main.post { listener(phase) }
    }

    fun forget(listener: (Phase) -> Unit) {
        listeners -= listener
    }

    // --- Options -----------------------------------------------------------------------------------

    private const val PREFS = "skytaps_skydive"
    val EFFORTS = listOf("low", "medium", "high")

    fun effort(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("effort", "low")?.takeIf { it in EFFORTS } ?: "low"

    fun setEffort(context: Context, value: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("effort", value).apply()
    }

    /** Leave the microphone open while a reply is read aloud, relying on the phone's echo cancellation. */
    fun keepListening(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("keep_listening", false)

    fun setKeepListening(context: Context, value: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("keep_listening", value).apply()
    }
}
