package io.github.himanshujain112.skytaps

import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.himanshujain112.skytaps.chat.ChatClient
import io.github.himanshujain112.skytaps.chat.UserNotice
import io.github.himanshujain112.skytaps.control.PhoneService
import io.github.himanshujain112.skytaps.gemini.GeminiClient
import io.github.himanshujain112.skytaps.live.ListeningService
import io.github.himanshujain112.skytaps.live.OfflineSpeech
import io.github.himanshujain112.skytaps.skydive.ChatGptAccount
import io.github.himanshujain112.skytaps.skydive.SkydiveSayActivity
import io.github.himanshujain112.skytaps.skydive.SkydiveService
import io.github.himanshujain112.skytaps.skydive.SkydiveStartActivity
import io.github.himanshujain112.skytaps.skydive.SkydiveState
import io.github.himanshujain112.skytaps.ui.*
import kotlinx.coroutines.*

class Skytaps : Application() {
    val chat by lazy { ChatClient(this) }
    val gemini by lazy { GeminiClient(this) }
    val planner by lazy { Planner(this) }
    val speech by lazy { OfflineSpeech(this) }
}

class AccountModel(application: Application) : AndroidViewModel(application) {
    val app = application as Skytaps
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    private var login: Job? = null
    var progress by mutableStateOf<Int?>(null)
        private set

    var skydiveEmail by mutableStateOf<String?>(null)
        private set
    var checkingSkydive by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            checkingSkydive = true
            try {
                skydiveEmail = withContext(Dispatchers.IO) {
                    if (ChatGptAccount.signedIn(app)) ChatGptAccount.email(app).orEmpty() else null
                }
            } finally {
                checkingSkydive = false
            }
        }
    }

    fun download() {
        if (busy) return
        login = runRequest {
            progress = 0
            try { app.speech.download { progress = it } } finally { progress = null }
        }
    }

    fun select(mode: Mode) {
        if (busy) return
        message = null
        if (mode != Mode.SKYDIVE && SkydiveState.running) {
            SkydiveService.stop(app)
        }
        app.planner.select(mode)
    }

    fun key(provider: Provider, value: String) {
        if (busy) return
        login = runRequest {
            require(provider.usesApiKey)
            if (value.isBlank() && app.planner.selected.value == provider) {
                app.planner.shareImages(false)
            }
            if (provider == Provider.OPENAI) app.chat.configureKey(value, app.planner.openAiVoice.value)
            else if (value.isBlank()) app.gemini.forgetKey() else app.gemini.saveKey(value)
        }
    }

    fun signIn() {
        if (busy) return
        if (app.planner.mode.value == Mode.SKYDIVE) login = runRequest { signInSkydive() }
    }

    private suspend fun signInSkydive() {
        val pending = ChatGptAccount.begin()
        SkydiveState.set(SkydiveState.Phase.Idle)
        SkydiveState.setSigningIn(true)
        try {
            val tokens = withContext(Dispatchers.IO) {
                ChatGptAccount.complete(app, pending) {
                    try {
                        app.startActivity(Intent(Intent.ACTION_VIEW, pending.authorizeUrl)
                            .addCategory(Intent.CATEGORY_BROWSABLE)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) {
                        throw UserNotice("No browser available for sign-in.")
                    }
                }
            }
            skydiveEmail = tokens.email.orEmpty()
            Toast.makeText(app, R.string.skydive_signed_in_toast, Toast.LENGTH_SHORT).show()
        } finally {
            SkydiveState.setSigningIn(false)
        }
    }

    fun cancel() {
        if (SkydiveState.signingIn) ChatGptAccount.cancel()
        login?.cancel()
    }

    override fun onCleared() {
        cancel()
    }

    fun signOut() {
        if (busy) return
        PhoneService.current.value?.dismiss()
        runRequest {
            if (app.planner.mode.value == Mode.SKYDIVE) {
                if (SkydiveState.running) SkydiveService.stop(app)
                withContext(Dispatchers.IO) { ChatGptAccount.signOut(app) }
                skydiveEmail = null
                SkydiveState.set(SkydiveState.Phase.Idle)
            }
        }
    }

    fun disconnectPreviousLogin() {
        if (!busy) login = runRequest { app.chat.signOut() }
    }

    private fun runRequest(block: suspend () -> Unit) = viewModelScope.launch {
        busy = true
        message = null
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ChatGptAccount.SignInError) {
            message = e.message
        } catch (e: UserNotice) {
            message = e.message
        } catch (_: Exception) {
            message = "Could not connect. Check your network and try again."
        } finally {
            busy = false
        }
    }
}

class MainActivity : ComponentActivity() {
    private val account by viewModels<AccountModel>()
    private val prefs by lazy { getSharedPreferences("setup", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SkyTheme {
                Box(Modifier.fillMaxSize().background(Mist).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.widthIn(max = 520.dp).fillMaxSize()) { App() }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        PhoneService.current.value?.dismiss()
    }

    private fun open(intent: Intent) {
        try { startActivity(intent) } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No app available for this action.", Toast.LENGTH_LONG).show()
        }
    }

    private fun hasMic() = checkSelfPermission(RECORD_AUDIO) == PERMISSION_GRANTED

    @Composable
    private fun App() {
        var ready by remember { mutableStateOf(prefs.getBoolean("complete", false)) }
        var mic by remember { mutableStateOf(hasMic()) }
        var disclosure by rememberSaveable { mutableStateOf(false) }
        val service by PhoneService.current.collectAsStateWithLifecycle()
        val email by account.app.chat.identity.collectAsStateWithLifecycle()
        val geminiReady by account.app.gemini.configured.collectAsStateWithLifecycle()
        val openAiReady by account.app.chat.configured.collectAsStateWithLifecycle()
        val mode by account.app.planner.mode.collectAsStateWithLifecycle()
        val phase by SkydiveState.phaseChanges.collectAsStateWithLifecycle()
        val speak by account.app.planner.geminiSpeak.collectAsStateWithLifecycle()
        val vision by account.app.planner.geminiVision.collectAsStateWithLifecycle()
        val images by account.app.planner.images.collectAsStateWithLifecycle()
        var settings by rememberSaveable { mutableStateOf(false) }
        var picker by rememberSaveable { mutableStateOf(false) }
        val downloaded by account.app.speech.available.collectAsStateWithLifecycle()
        val live by ListeningService.active.collectAsStateWithLifecycle()
        var consent by rememberSaveable { mutableStateOf(false) }
        var opening by remember { mutableStateOf(false) }
        fun begin() {
            try {
                opening = true
                ListeningService.start(this)
            } catch (_: RuntimeException) {
                opening = false
                Toast.makeText(this, "Couldn't start the microphone. Check permissions.", Toast.LENGTH_LONG).show()
            }
        }
        val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
        LaunchedEffect(live, opening) {
            if (opening && live) {
                opening = false
                moveTaskToBack(true)
            }
        }
        fun startMode() {
            if (mode == Mode.SKYDIVE) {
                open(Intent(this, SkydiveStartActivity::class.java))
            } else if (account.app.planner.explained() && (mode.streamsAudio || downloaded)) {
                begin()
            } else consent = true
        }
        var pendingStart by rememberSaveable { mutableStateOf<Mode?>(null) }
        val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            mic = granted
            if (granted && pendingStart == mode && service != null) startMode()
            pendingStart = null
        }
        LifecycleResumeEffect(Unit) {
            mic = hasMic()
            onPauseOrDispose { }
        }
        fun microphone(start: Boolean = false) {
            if (mic || (prefs.getBoolean("askedMic", false) && !shouldShowRequestPermissionRationale(RECORD_AUDIO))) {
                open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
            } else {
                prefs.edit { putBoolean("askedMic", true) }
                pendingStart = if (start) mode else null
                request.launch(RECORD_AUDIO)
            }
        }
        val access = Access(service != null, mic, enableService = {
            if (service == null) disclosure = true else open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }, enableMicrophone = { microphone() })
        val connection = Connection(mode, { picker = true },
            account.skydiveEmail, geminiReady, openAiReady,
            mode == Mode.SKYDIVE && account.checkingSkydive,
            speak, account.app.planner::speak, vision, account.app.planner::chooseVision,
            images, account.app.planner::shareImages, account::key,
            account.busy, account.message, account::signIn, account::cancel, account::signOut,
            if (email != null) account::disconnectPreviousLogin else null)

        fun withAccess(voice: Boolean, start: Boolean = false, action: () -> Unit) {
            when {
                account.busy || !connection.configured -> settings = true
                !access.service -> access.enableService()
                voice && !access.microphone -> microphone(start)
                else -> action()
            }
        }

        when {
            !ready -> Onboarding(access, connection, choose = account::select) {
                account.app.planner.rememberMode()
                prefs.edit { putBoolean("complete", true) }
                ready = true
            }
            settings -> SettingsScreen(access, connection) { settings = false }
            else -> Home(connection, phase, settings = { settings = true }, start = {
                when {
                    mode == Mode.SKYDIVE && SkydiveState.running -> moveTaskToBack(true)
                    mode == Mode.SKYDIVE && account.skydiveEmail == null -> settings = true
                    else -> withAccess(voice = true, start = true, action = ::startMode)
                }
            }, command = { spoken ->
                if (mode == Mode.SKYDIVE && phase is SkydiveState.Phase.Live) {
                    open(Intent(this, SkydiveSayActivity::class.java))
                } else withAccess(voice = spoken) {
                    open(CommandActivity.intent(this, spoken, fromHome = true))
                }
            }, showControls = {
                if (mode == Mode.SKYDIVE && SkydiveState.running) {
                    SkydiveService.stop(this)
                } else withAccess(voice = false) {
                    service?.showControls()
                    moveTaskToBack(true)
                }
            }, github = { url ->
                open(Intent(Intent.ACTION_VIEW, url.toUri()))
            })
        }

        if (picker) ModePicker(connection, choose = {
            account.select(it)
            picker = false
        }, dismiss = { picker = false })

        if (consent) LiveConsent(
            connection, downloaded, account.progress, account.message, account::download,
            close = { account.cancel(); consent = false },
            begin = {
                consent = false
                account.app.planner.rememberExplanation()
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(POST_NOTIFICATIONS) != PERMISSION_GRANTED &&
                    !prefs.getBoolean("askedNotices", false)) {
                    prefs.edit { putBoolean("askedNotices", true) }
                    notifications.launch(POST_NOTIFICATIONS)
                } else begin()
            }
        )

        if (disclosure) AlertDialog(
            onDismissRequest = { disclosure = false },
            title = { Text("Allow phone control?") },
            text = { Text("Skytaps uses Accessibility to read controls in other apps, tap, scroll and type. Routine actions run automatically.\n\nConnected tasks can send your request, app name and visible labels to OpenAI or Google. Screen sharing requires your approval. Images may include private messages.\n\nTo agree, continue and turn on Skytaps in Accessibility settings. You can turn it off there at any time.") },
            confirmButton = {
                TextButton(onClick = { disclosure = false; open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                    Text("Agree and continue")
                }
            },
            dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Cancel") } }
        )
    }
}
