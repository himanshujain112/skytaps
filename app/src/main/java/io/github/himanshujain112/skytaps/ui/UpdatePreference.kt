package io.github.himanshujain112.skytaps.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import io.github.himanshujain112.skytaps.R
import io.github.himanshujain112.skytaps.updates.*

@Suppress("DEPRECATION")
internal fun Context.installedVersion() = packageManager.getPackageInfo(packageName, 0).versionName ?: "Unknown"
private fun Context.updates() = getSharedPreferences("release-checks", Context.MODE_PRIVATE)

@Composable
internal fun UpdatePreference() {
    val prefs = LocalContext.current.updates()
    var automatic by remember { mutableStateOf(prefs.getBoolean("automatic", false)) }
    Row(Modifier.fillMaxWidth().toggleable(automatic, role = Role.Switch) { enabled ->
        automatic = enabled
        prefs.edit { putBoolean("automatic", enabled) }
    }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text("Auto-update", color = Ink, fontWeight = FontWeight.SemiBold)
            Text("Checks daily. You approve installs.", color = Subtle, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Switch(checked = automatic, onCheckedChange = null, colors = SwitchDefaults.colors(
            uncheckedTrackColor = Edge, uncheckedBorderColor = Color(0xFF999FB6),
            uncheckedThumbColor = Subtle, checkedTrackColor = Purple, checkedThumbColor = Color.White))
    }
}

@Composable
private fun availableUpdate(): UpdateResult.Available? {
    val context = LocalContext.current
    val prefs = context.updates()
    if (!prefs.getBoolean("automatic", false)) return null
    val version = remember { context.installedVersion() }
    val cached = remember { compareRelease(version, prefs.getString("available", null).orEmpty()) }
    val release by produceState(cached as? UpdateResult.Available, version) {
        val now = System.currentTimeMillis()
        if (!dueForCheck(now, prefs.getLong("checked", 0))) return@produceState
        val result = checkRelease(version)
        if (result != UpdateResult.Failed) value = result as? UpdateResult.Available
        prefs.edit {
            putLong("checked", now)
            putString("available", value?.tag)
        }
    }
    return release
}

@Composable
internal fun GitHubLinks(open: (String) -> Unit) {
    val release = availableUpdate()
    val largeText = LocalDensity.current.fontScale > 1.5f
    var review by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { open(REPOSITORY) }) {
            Glyph(R.drawable.ic_code, Subtle, 18)
            Spacer(Modifier.width(7.dp))
            Text(if (release == null && !largeText) "Open source on GitHub" else "GitHub",
                color = Subtle, fontSize = 13.sp)
            Spacer(Modifier.width(4.dp))
            Glyph(R.drawable.ic_external, Subtle, 14)
        }
        if (release != null) {
            TextButton(onClick = { review = true }) {
                Text(if (largeText) "Update" else "Update available", fontSize = 13.sp)
            }
        }
    }
    if (review && release != null) {
        val debug = LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        AlertDialog(onDismissRequest = { review = false }, containerColor = Color.White, titleContentColor = Ink,
            title = { Text("Skytaps ${release.tag} is available", fontWeight = FontWeight.Bold) },
            text = {
                Text(if (debug) "This is a debug build. Release APKs may use a different signing key."
                    else "Review the release on GitHub before installing.")
            },
            confirmButton = {
                TextButton(onClick = { review = false; open(release.url) }) { Text("View release") }
            },
            dismissButton = { TextButton(onClick = { review = false }) { Text("Close") } })
    }
}
