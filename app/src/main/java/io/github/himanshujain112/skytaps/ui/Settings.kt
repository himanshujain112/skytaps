package io.github.himanshujain112.skytaps.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.himanshujain112.skytaps.GeminiVision
import io.github.himanshujain112.skytaps.GeminiVoice
import io.github.himanshujain112.skytaps.Mode
import io.github.himanshujain112.skytaps.OpenAiVoice
import io.github.himanshujain112.skytaps.Provider
import io.github.himanshujain112.skytaps.R

@Composable
fun SettingsScreen(access: Access, connection: Connection, back: () -> Unit) {
    BackHandler(onBack = back)
    val context = LocalContext.current
    val version = remember { context.installedVersion() }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Glyph(R.drawable.ic_back, Ink, label = "Back") }
            Text("Settings", Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("v$version", fontSize = 13.sp, color = Subtle)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ModeSettings(connection)
            Text("Permissions", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Permissions(access)
            Panel { UpdatePreference() }
            connection.disconnectPreviousLogin?.let { disconnect ->
                TextButton(onClick = disconnect, enabled = !connection.busy) {
                    Text("Disconnect previous ChatGPT login")
                }
            }
            OpenSourceLicenses()
        }
    }
}

@Composable
fun ModeSettings(connection: Connection) {
    Panel {
        ModeSelector(connection)
        HorizontalDivider(color = Edge)
        Spacer(Modifier.height(12.dp))
        if (connection.mode == Mode.SKYDIVE) SkydiveSettings(connection)
        else when (connection.provider) {
            Provider.LOCAL -> Body("Speech stays on this phone. Try “Open Clock” or “Go home”.")
            Provider.OPENAI, Provider.GEMINI -> ApiSettings(connection)
        }
        if (connection.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
            TextButton(onClick = connection.cancel) { Text("Cancel") }
        }
        connection.message?.let { Text(it, color = Bad, modifier = Modifier.padding(vertical = 8.dp)) }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ApiSettings(connection: Connection) {
    val openAI = connection.provider == Provider.OPENAI
    val company = if (openAI) "OpenAI" else "Google"
    Body("$company receives live audio and visible screen labels. API charges apply.")
    if (connection.mode.gemini == GeminiVoice.DUPLEX)
        Body("Duplex listens while replying. Connected time, including silence, and reasoning can cost extra.")
    if (connection.mode.openAi == OpenAiVoice.LIVE)
        Body("Phone actions use a separate Responses model. Both models can incur charges.")
    ApiKey(connection)
    if (!openAI) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("Speak replies", Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Switch(connection.speak, onCheckedChange = connection.setSpeak)
        }
        Text("Nimbus stays quiet during actions. Muting playback does not reduce audio charges.",
            color = Subtle, fontSize = 13.sp)
    }
    if (!openAI || connection.mode.openAi == OpenAiVoice.REALTIME) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("Share screen images", Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Switch(connection.images, onCheckedChange = connection.shareImages)
        }
        Text("During live sessions only. Images can contain private information.",
            color = Subtle, fontSize = 13.sp)
        if (!openAI && connection.images) {
            Text("Visual planning", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            GeminiVision.entries.forEach { choice ->
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).selectable(
                    selected = connection.vision == choice, enabled = !connection.busy,
                    onClick = { connection.setVision(choice) }
                ), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = connection.vision == choice, onClick = null)
                    Spacer(Modifier.width(10.dp))
                    Text(choice.title, color = Ink, fontSize = 15.sp)
                }
            }
            Text("Computer Use sends eligible screenshots and commands to a separate Gemini model for complex tasks. Extra API charges apply.",
                color = Subtle, fontSize = 13.sp)
        }
    }
}

@Composable
internal fun ChatGptSignIn(signIn: () -> Unit) {
    Button(onClick = signIn, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 3.dp),
        shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = Color.Black)) {
        Glyph(R.drawable.ic_openai, Color.White, 48)
        Text(stringResource(R.string.skydive_sign_in), color = Color.White, fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 12.dp))
    }
}

@Composable
internal fun ApiKey(connection: Connection) {
    if (connection.configured) {
        TextButton(onClick = { connection.key(connection.provider, "") }, enabled = !connection.busy) { Text("Remove API key") }
    } else {
        val handler = LocalUriHandler.current
        val key = remember(connection.provider) { TextFieldState() }
        TextButton(onClick = {
            handler.openUri(if (connection.provider == Provider.OPENAI) "https://platform.openai.com/api-keys" else "https://aistudio.google.com/apikey")
        }) { Text("Get an API key") }
        OutlinedSecureTextField(key, enabled = !connection.busy,
            label = { Text("Your API key") }, modifier = Modifier.fillMaxWidth(),
            textObfuscationMode = TextObfuscationMode.Hidden, shape = RoundedCornerShape(14.dp))
        Text("Encrypted on this device", color = Subtle, fontSize = 13.sp, modifier = Modifier.padding(vertical = 9.dp))
        if (!connection.busy) Primary("Connect ${connection.provider.title}", enabled = key.text.isNotBlank(), icon = null) {
            connection.key(connection.provider, key.text.toString())
        }
    }
}
