// SPDX-License-Identifier: AGPL-3.0-or-later
// MobileRun Portal, Copyright (C) 2025 Niels Schmidt and contributors.
// Modified for Skytaps by Skytaps contributors on 2026-12-19. See NOTICE.md.

package io.github.himanshujain112.skytaps.skydive

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.himanshujain112.skytaps.MainActivity
import io.github.himanshujain112.skytaps.R
import io.github.himanshujain112.skytaps.control.PhoneService
import io.github.himanshujain112.skytaps.ui.*

/** Asks for the microphone and screen sharing, then starts a session. Also the assistant entry point. */
class SkydiveStartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val problem = when {
            !ChatGptAccount.signedIn(this) -> R.string.skydive_error_sign_in_first
            PhoneService.current.value == null -> R.string.skydive_error_accessibility
            else -> 0
        }
        if (problem != 0) {
            Toast.makeText(this, problem, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            return finish()
        }
        if (SkydiveState.running) return finish()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) askToShare()
        else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) return askToShare()
        Toast.makeText(this, R.string.skydive_error_microphone, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun askToShare() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val ask = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        startActivityForResult(ask, SHARE)
    }

    @Deprecated("Activity result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == SHARE && resultCode == RESULT_OK && data != null) {
            PhoneService.current.value?.dismiss()
            SkydiveService.start(this, data)
        }
        finish()
    }

    private companion object {
        const val MIC = 1
        const val SHARE = 2
    }
}

/** A small box for typing to ChatGPT during a session. */
class SkydiveSayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SkyTheme {
                var draft by remember { mutableStateOf("") }
                val focus = remember { FocusRequester() }
                fun send() {
                    val text = draft.trim()
                    if (text.isEmpty()) return
                    SkydiveService.say(this, text)
                    finish()
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
                Box(Modifier.fillMaxSize().background(Ink.copy(alpha = .45f)).safeDrawingPadding().imePadding(),
                    contentAlignment = Alignment.BottomCenter) {
                    Surface(Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
                        Column(Modifier.padding(24.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.skydive_type), Modifier.weight(1f),
                                    fontWeight = FontWeight.Bold, fontSize = 22.sp)
                                IconButton(onClick = { finish() }) {
                                    Glyph(R.drawable.ic_close, Ink, label = stringResource(R.string.skydive_close))
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = draft, onValueChange = { draft = it.take(8192) },
                                placeholder = { Text(stringResource(R.string.skydive_say_hint)) },
                                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().focusRequester(focus),
                                maxLines = 5,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { send() })
                            )
                            Spacer(Modifier.height(16.dp))
                            Primary(stringResource(R.string.skydive_say_send), draft.isNotBlank(), R.drawable.ic_up) { send() }
                        }
                    }
                }
            }
        }
    }
}

/** Where the browser lands after "Sign in with ChatGPT": back to Skytaps. */
class SkydiveReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}

/** Quick Settings tile: start or stop Skydive. */
class SkydiveTile : TileService() {
    private val listener: (SkydiveState.Phase) -> Unit = { refresh() }

    override fun onStartListening() {
        SkydiveState.observe(listener)
    }

    override fun onStopListening() {
        SkydiveState.forget(listener)
    }

    private fun refresh() {
        val tile = qsTile ?: return
        tile.state = if (SkydiveState.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onClick() {
        if (SkydiveState.running) {
            SkydiveService.stop(this)
            return
        }
        val intent = Intent(this, SkydiveStartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            startLegacy(intent)
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun startLegacy(intent: Intent) = startActivityAndCollapse(intent)
}
