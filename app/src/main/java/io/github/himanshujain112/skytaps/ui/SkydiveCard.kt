package io.github.himanshujain112.skytaps.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.himanshujain112.skytaps.R
import io.github.himanshujain112.skytaps.skydive.SkydiveState

@Composable
internal fun SkydiveStatus(ended: SkydiveState.Phase.Ended) {
    Text(
        if (ended.accessDenied) stringResource(R.string.skydive_no_access)
        else ended.message.ifBlank { stringResource(R.string.skydive_error_generic) },
        color = Bad, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
        maxLines = 3, overflow = TextOverflow.Ellipsis
    )
}

@Composable
internal fun SkydiveSettings(connection: Connection) {
    val app = LocalContext.current.applicationContext
    var options by remember { mutableStateOf(false) }
    val signingIn by SkydiveState.signingInChanges.collectAsStateWithLifecycle()
    val email = connection.account
    Body("Unofficial integration using a private ChatGPT service. Access may change. Sessions share your screen and microphone with ChatGPT.")
    Spacer(Modifier.height(10.dp))
    when {
        connection.checking -> Text(stringResource(R.string.skydive_checking), color = Subtle)
        signingIn -> Text(stringResource(R.string.skydive_signing_in), color = Subtle)
        email == null && !connection.busy ->
            ChatGptSignIn(connection.signIn)
        email != null -> {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { options = true }, enabled = !connection.busy) {
                    Text(stringResource(R.string.skydive_options))
                }
                TextButton(onClick = connection.signOut, enabled = !connection.busy) {
                    Text(stringResource(R.string.skydive_sign_out))
                }
            }
        }
    }

    if (options) {
        var effort by remember { mutableStateOf(SkydiveState.effort(app)) }
        var keepListening by remember { mutableStateOf(SkydiveState.keepListening(app)) }
        val efforts = listOf(
            "low" to R.string.skydive_effort_low,
            "medium" to R.string.skydive_effort_medium,
            "high" to R.string.skydive_effort_high,
        )
        AlertDialog(
            onDismissRequest = { options = false },
            title = { Text(stringResource(R.string.skydive_options), fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.skydive_effort_title), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    efforts.forEach { (value, label) ->
                        Row(Modifier.fillMaxWidth().clickable {
                            effort = value
                            SkydiveState.setEffort(app, value)
                        }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = effort == value, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(label), color = Ink)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.skydive_speaking_title), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    listOf(false to R.string.skydive_speaking_pause, true to R.string.skydive_speaking_listen).forEach { (value, label) ->
                        Row(Modifier.fillMaxWidth().clickable {
                            keepListening = value
                            SkydiveState.setKeepListening(app, value)
                        }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = keepListening == value, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(label), color = Ink)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.skydive_speaking_hint), color = Subtle, fontSize = 13.sp, lineHeight = 19.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { options = false }) { Text(stringResource(R.string.skydive_close)) }
            }
        )
    }
}
