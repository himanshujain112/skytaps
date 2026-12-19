package io.github.himanshujain112.skytaps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.himanshujain112.skytaps.GeminiVoice
import io.github.himanshujain112.skytaps.Mode
import io.github.himanshujain112.skytaps.OpenAiVoice
import io.github.himanshujain112.skytaps.Provider
import io.github.himanshujain112.skytaps.R
import io.github.himanshujain112.skytaps.skydive.SkydiveState

@Composable
internal fun Home(
    connection: Connection,
    phase: SkydiveState.Phase,
    settings: () -> Unit,
    start: () -> Unit,
    command: (Boolean) -> Unit,
    showControls: () -> Unit,
    github: (String) -> Unit
) {
    val skydive = connection.mode == Mode.SKYDIVE
    val live = skydive && phase is SkydiveState.Phase.Live
    val connecting = skydive && phase is SkydiveState.Phase.Connecting
    val ended = if (skydive) phase as? SkydiveState.Phase.Ended else null
    val active = live || connecting
    val enabled = !connection.busy && !connection.checking
    var help by rememberSaveable { mutableStateOf(false) }
    val mascot = @Composable {
        NimbusButton(enabled, skydive, live, connecting, start, command, showControls)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val horizontal = maxWidth > maxHeight && maxHeight < 440.dp
        val largeText = LocalDensity.current.fontScale > 1.4f
        val compact = maxHeight < 560.dp || largeText
        val tight = maxHeight < 315.dp || (maxHeight < 560.dp && largeText)
        val inset = if (maxWidth < 350.dp || horizontal) 16.dp else 24.dp
        val greeting = @Composable { Greeting(live, connecting, ended, compact, tight) }
        val actions = @Composable { StartActions(connection, enabled, active, tight, start) }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = inset).height(if (compact) 56.dp else 72.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Brand() }
                IconButton(onClick = { help = true }) {
                    Glyph(R.drawable.ic_help, Ink, 23, "How it works")
                }
                IconButton(onClick = settings, modifier = Modifier.background(Color.White, CircleShape)) {
                    Glyph(R.drawable.ic_tune, Ink, 22, "Settings")
                }
            }

            if (horizontal) {
                Row(Modifier.fillMaxWidth().weight(1f).padding(horizontal = inset),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(if (largeText) .35f else .43f), contentAlignment = Alignment.Center) { mascot() }
                    Column(Modifier.weight(if (largeText) .65f else .57f), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (this@BoxWithConstraints.maxHeight >= 290.dp || ended != null) {
                            greeting()
                            Spacer(Modifier.height(8.dp))
                        }
                        actions()
                    }
                }
            } else {
                Spacer(Modifier.weight(if (compact) .08f else .16f))
                greeting()
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { mascot() }
                Box(Modifier.padding(horizontal = inset).widthIn(max = 344.dp)) { actions() }
                Spacer(Modifier.weight(if (compact) .08f else .17f))
            }
            Box(Modifier.padding(bottom = if (compact) 0.dp else 8.dp)) { GitHubLinks(github) }
        }
    }
    if (help) HowItWorks(skydive) { help = false }
}

@Composable
private fun Greeting(live: Boolean, connecting: Boolean, error: SkydiveState.Phase.Ended?, compact: Boolean, tight: Boolean) {
    Column(Modifier.padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!tight) {
            Text(when {
                live -> "Skydive is live"
                connecting -> "Connecting…"
                else -> "How can I help?"
            }, color = Ink, fontWeight = FontWeight.Bold, letterSpacing = (-1.2).sp,
                autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = if (compact) 27.sp else 35.sp),
                maxLines = 1, textAlign = TextAlign.Center)
            Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        }
        if (error != null) SkydiveStatus(error)
        else Text(buildAnnotatedString {
            if (live || connecting) append(if (tight) "Skydive" else "Tap Nimbus to return to your session.")
            else {
                append(if (tight) "Say " else "Tap Nimbus and say ")
                withStyle(SpanStyle(color = Purple, fontWeight = FontWeight.SemiBold)) {
                    append("“Open\u00A0Clock”")
                }
            }
        }, color = Subtle, fontSize = if (compact) 14.sp else 16.sp,
            lineHeight = if (compact) 18.sp else 22.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun StartActions(connection: Connection, enabled: Boolean, active: Boolean, tight: Boolean, start: () -> Unit) {
    val shape = RoundedCornerShape(21.dp)
    val label = when {
        active -> if (tight) "Return" else "Return to session"
        tight -> "Start"
        else -> "Start automating"
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(onClick = start, enabled = enabled, shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
            contentPadding = PaddingValues(0.dp),
            modifier = Modifier.fillMaxWidth().shadow(if (enabled) 10.dp else 0.dp, shape,
                ambientColor = Purple, spotColor = Purple)) {
            Row(Modifier.fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(Color(0xFF6957EF), Color(0xFF4F3ADC))),
                    alpha = if (enabled) 1f else .45f)
                .heightIn(min = 60.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Glyph(if (active) R.drawable.ic_arrow else R.drawable.ic_mic, Color.White, 22)
                Spacer(Modifier.width(10.dp))
                Text(label,
                    color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(12.dp))
        Surface(shape = RoundedCornerShape(24.dp), color = Color.White.copy(alpha = .85f)) {
            ModeSelector(connection, home = true)
        }
    }
}

@Composable
private fun NimbusButton(
    enabled: Boolean, skydive: Boolean, live: Boolean, connecting: Boolean,
    start: () -> Unit, command: (Boolean) -> Unit, showControls: () -> Unit
) {
    var shortcuts by remember { mutableStateOf(false) }
    Box(Modifier.sizeIn(maxWidth = 396.dp, maxHeight = 396.dp).aspectRatio(1f).nimbusBackdrop(),
        contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize(.62f).clip(CircleShape)
            .semantics { contentDescription = "Nimbus" }
            .combinedClickable(enabled = enabled, role = Role.Button,
                onClickLabel = if (live || connecting) "Return to Skydive" else "Start with Nimbus",
                onLongClickLabel = "Nimbus shortcuts", onLongClick = { shortcuts = true },
                onClick = start)) {
            AndroidView(factory = { NimbusView(it) }, modifier = Modifier.fillMaxSize())
            DropdownMenu(expanded = shortcuts, onDismissRequest = { shortcuts = false }) {
                if (!skydive) DropdownMenuItem(
                    text = { Text("Speak once") }, leadingIcon = { Glyph(R.drawable.ic_mic, size = 20) },
                    onClick = { shortcuts = false; command(true) })
                DropdownMenuItem(
                    text = { Text(if (skydive && !live) "Type locally" else "Type a command") },
                    leadingIcon = { Glyph(R.drawable.ic_keyboard, size = 20) }, enabled = !connecting,
                    onClick = { shortcuts = false; command(false) })
                DropdownMenuItem(
                    text = { Text(if (live || connecting) "Stop Skydive" else "Show Nimbus") },
                    leadingIcon = { Glyph(if (live || connecting) R.drawable.ic_stop else R.drawable.ic_cursor, size = 20) },
                    onClick = { shortcuts = false; showControls() })
            }
        }
    }
}

@Composable
private fun HowItWorks(skydive: Boolean, dismiss: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, containerColor = Color.White, titleContentColor = Ink,
        title = { Text("How it works", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Hint(R.drawable.ic_mic, "Pick a mode, tap Nimbus and say “Open Clock”.")
                Hint(R.drawable.ic_keyboard, "Hold Nimbus on Home to type or see shortcuts.")
                Hint(R.drawable.ic_stop, if (skydive) "Use Stop on the Skydive bar to end sharing."
                    else "Tap the floating cloud to pause or stop.")
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Got it") } })
}

@Composable
fun LiveConsent(
    connection: Connection, downloaded: Boolean, progress: Int?, error: String?,
    download: () -> Unit, close: () -> Unit, begin: () -> Unit
) {
    val provider = connection.provider
    val stream = connection.mode.streamsAudio
    val needsModel = !downloaded && !stream
    AlertDialog(
        onDismissRequest = close,
        icon = { AndroidView(factory = { NimbusView(it) }, modifier = Modifier.size(76.dp)) },
        title = { Text("Live listening", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (provider) {
                    Provider.LOCAL -> "Nimbus listens continuously in English and runs matching commands on this phone. Audio stays on your device."
                    Provider.OPENAI -> "${connection.mode.title} streams microphone audio to OpenAI and speaks back. Phone actions use screen labels. API charges apply."
                    Provider.GEMINI -> "${connection.mode.title} streams microphone audio and screen labels to Google. Nimbus shows English replies. Gemini can retain session context for reconnection. API charges apply."
                })
                if (connection.mode.openAi == OpenAiVoice.LIVE)
                    Text("Phone actions use a separate Responses model. Both models can incur charges.")
                if (connection.images) Text("Live screen images will also be shared. They may include personal information. Turn this off in Settings.")
                if (connection.mode == Mode.GEMINI_LIVE)
                    Text("A direct voice request can send a message in a recognized chat. Say “type” to draft without sending.")
                if (provider == Provider.GEMINI && connection.mode.gemini == GeminiVoice.DUPLEX)
                    Text("Duplex listens while speaking. Connected time, including silence, and reasoning can be billed. Tap Nimbus to end the session.")
                if (provider == Provider.GEMINI && connection.images && connection.vision.model != null)
                    Text("${connection.vision.title} also receives eligible screenshots and commands to plan actions. This can incur additional charges.")
                Text("Nearby voices can start tasks. Routine actions run automatically. Tap Nimbus to review sensitive actions or stop. Say “stop listening” to end the session.")
                if (needsModel && progress == null) Text("Download the Vosk English model once (40 MB).")
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Text("Downloading speech model · $progress%")
                }
                if (error != null && needsModel && progress == null) Text(error, color = Bad)
            }
        },
        confirmButton = {
            if (progress == null) Button(onClick = if (needsModel) download else begin) {
                Text(if (needsModel) "Download model" else "Start listening")
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}
