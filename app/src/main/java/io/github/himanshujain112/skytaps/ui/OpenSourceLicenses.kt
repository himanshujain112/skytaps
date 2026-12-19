package io.github.himanshujain112.skytaps.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val documents = mapOf(
    "AGPL-3.0.txt" to "GNU AGPL v3",
    "Third-party.txt" to "Credits and notices",
    "MIT.txt" to "MIT",
    "Apache-2.0.txt" to "Apache 2.0",
    "BSD-3-Clause.txt" to "BSD 3-Clause",
)

@Composable
internal fun OpenSourceLicenses() {
    var visible by rememberSaveable { mutableStateOf(false) }
    var document by rememberSaveable { mutableStateOf<String?>(null) }
    TextButton(onClick = { visible = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Open-source licenses")
    }
    if (!visible) return
    val close = { document = null; visible = false }
    val file = document
    AlertDialog(
        onDismissRequest = { if (file == null) close() else document = null },
        title = { Text(documents[file] ?: "Open-source licenses") },
        text = {
            key(file) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (file == null) {
                        Text("Skytaps © 2026 Skytaps contributors. You can redistribute and modify this app under GNU AGPL v3 or later. It comes without warranty.")
                        Text("Includes modified MobileRun Portal code © 2025 Niels Schmidt. Each GitHub release includes the source.")
                        documents.forEach { (path, title) ->
                            TextButton(onClick = { document = path }) { Text(title) }
                        }
                    } else {
                        val assets = LocalContext.current.assets
                        val content by produceState("", file) {
                            value = withContext(Dispatchers.IO) {
                                assets.open("licenses/$file").bufferedReader().use { it.readText() }
                            }
                        }
                        content.split("\n\n").forEach { paragraph -> Text(paragraph.trim()) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Close") } },
        dismissButton = {
            if (file != null) TextButton(onClick = { document = null }) { Text("Back") }
        },
    )
}
