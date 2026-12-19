package io.github.himanshujain112.skytaps.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.himanshujain112.skytaps.GeminiVision
import io.github.himanshujain112.skytaps.Mode
import io.github.himanshujain112.skytaps.Provider
import io.github.himanshujain112.skytaps.R

class Access(
    val service: Boolean, val microphone: Boolean,
    val enableService: () -> Unit, val enableMicrophone: () -> Unit
)

class Connection(
    val mode: Mode, val pickMode: () -> Unit,
    val account: String?, val gemini: Boolean, val openAi: Boolean, val checking: Boolean,
    val speak: Boolean, val setSpeak: (Boolean) -> Unit,
    val vision: GeminiVision, val setVision: (GeminiVision) -> Unit,
    val images: Boolean, val shareImages: (Boolean) -> Unit,
    val key: (Provider, String) -> Unit, val busy: Boolean, val message: String?,
    val signIn: () -> Unit, val cancel: () -> Unit, val signOut: () -> Unit,
    val disconnectPreviousLogin: (() -> Unit)?
) {
    val provider get() = mode.provider
    val configured get() = when (provider) {
        Provider.LOCAL -> true
        Provider.OPENAI -> openAi
        Provider.GEMINI -> gemini
    }
}

@Composable
fun Onboarding(access: Access, connection: Connection, choose: (Mode) -> Unit, finish: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    fun back() { connection.cancel(); page-- }
    BackHandler(page > 0) { back() }
    Column(Modifier.fillMaxSize().padding(horizontal = if (page == 2) 20.dp else 24.dp)) {
        Row(Modifier.fillMaxWidth().height(if (page == 2) 60.dp else 80.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page == 0) Brand() else {
                IconButton(onClick = ::back) { Glyph(R.drawable.ic_back, Ink, label = "Back") }
                Text("Setup", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${page + 1} of 3", color = Subtle, fontSize = 13.sp, modifier = Modifier.padding(end = 5.dp))
                repeat(3) { i ->
                    Box(Modifier.size(if (i == page) 23.dp else 8.dp, 7.dp)
                        .background(if (i <= page) Purple else Color(0xFFDADCEB), RoundedCornerShape(8.dp)))
                }
            }
        }
        key(page) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                when (page) {
                    0 -> {
                        Spacer(Modifier.height(12.dp))
                        WelcomeArt(Modifier.fillMaxWidth().heightIn(max = 316.dp).aspectRatio(1.23f))
                        Spacer(Modifier.height(34.dp))
                        Heading("Your phone,\nyour voice.")
                        Spacer(Modifier.height(14.dp))
                        Body("Tell Skytaps what you want to do. It can open apps, find buttons, scroll and type while you stay in control.")
                        Spacer(Modifier.height(24.dp))
                        Hint(R.drawable.ic_shield, "Nimbus pauses for sensitive actions. Tap the cloud to stop at any time.")
                    }
                    1 -> {
                        Spacer(Modifier.height(28.dp))
                        Heading("Allow access")
                        Spacer(Modifier.height(12.dp))
                        Body("Enable Accessibility to control your phone. You can skip the microphone and type instead.")
                        Spacer(Modifier.height(28.dp))
                        Permissions(access, details = true)
                        Spacer(Modifier.height(24.dp))
                        Hint(R.drawable.ic_shield, "You can turn off either permission in Android settings. Screen sharing is off by default.")
                    }
                    else -> {
                        Heading("Choose a mode")
                        Spacer(Modifier.height(14.dp))
                        ModeChoices(connection, choose)
                    }
                }
                if (page != 2) Spacer(Modifier.height(18.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        when (page) {
            0 -> Primary("Get started") { page++ }
            1 -> {
                Primary(if (access.service) "Continue" else "Enable Accessibility") {
                    if (access.service) page++ else access.enableService()
                }
                if (!access.service) TextButton(onClick = { page++ }, modifier = Modifier.fillMaxWidth()) {
                    Text("Set up later")
                }
            }
            else -> FinishSetup(connection, finish)
        }
        Spacer(Modifier.height(if (page == 2) 8.dp else 20.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FinishSetup(connection: Connection, finish: () -> Unit) {
    val mode = connection.mode
    val connected = if (mode == Mode.SKYDIVE) connection.account != null else connection.configured
    var enterKey by rememberSaveable(mode) { mutableStateOf(false) }
    when {
        connection.checking -> Text(stringResource(R.string.skydive_checking), color = Subtle)
        connected -> Primary("Done", enabled = !connection.busy, click = finish)
        mode.provider.usesApiKey -> {
            Primary("Add ${mode.provider.title} API key", icon = null) { enterKey = true }
            if (enterKey) {
                val dismiss = { connection.cancel(); enterKey = false }
                ModalBottomSheet(onDismissRequest = dismiss, containerColor = Color.White) {
                    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
                        Text(mode.title, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Body("API charges may apply.")
                        ApiKey(connection)
                        if (connection.busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            TextButton(onClick = dismiss) { Text("Cancel") }
                        }
                        connection.message?.let { Text(it, color = Bad) }
                    }
                }
            }
        }
        connection.busy -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = connection.cancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
        else -> {
            connection.message?.let { Text(it, color = Bad, modifier = Modifier.padding(bottom = 8.dp)) }
            ChatGptSignIn(connection.signIn)
        }
    }
    if (!connected && !connection.busy && !connection.checking) {
        TextButton(onClick = finish, modifier = Modifier.fillMaxWidth()) { Text("Set up later") }
    }
}

@Composable
fun Hint(icon: Int, label: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Glyph(icon, Purple, 20)
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 14.sp, lineHeight = 21.sp, color = Subtle)
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Color.White,
        border = BorderStroke(1.dp, Edge)) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), content = content)
    }
}

@Composable
fun Permissions(access: Access, details: Boolean = false) {
    Panel {
        PermissionRow(R.drawable.ic_access, "Accessibility", access.service, access.enableService,
            if (details) "Reads visible controls and performs actions like tapping and scrolling on your behalf." else null)
        HorizontalDivider(color = Edge)
        PermissionRow(R.drawable.ic_mic, "Microphone", access.microphone, access.enableMicrophone,
            if (details) "Android dictation may use the network. Cloud voice sessions stream audio to your provider." else null)
    }
}

@Composable
private fun PermissionRow(icon: Int, name: String, active: Boolean, open: () -> Unit, detail: String?) {
    Surface(onClick = open, color = Color.White, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(vertical = 15.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(35.dp).clip(RoundedCornerShape(12.dp)).background(Lilac), Alignment.Center) {
                    Glyph(icon, size = 20)
                }
                Spacer(Modifier.width(11.dp))
                Text(name, Modifier.weight(1f), color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Status(active)
                Spacer(Modifier.width(6.dp))
                Glyph(R.drawable.ic_chevron, Subtle, 16)
            }
            if (detail != null) {
                Spacer(Modifier.height(10.dp))
                Text(detail, color = Subtle, fontSize = 14.sp, lineHeight = 20.sp)
                if (!active) Text("Allow $name", color = Purple, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 9.dp))
            }
        }
    }
}
