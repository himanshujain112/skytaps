package io.github.himanshujain112.skytaps.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.himanshujain112.skytaps.Mode
import io.github.himanshujain112.skytaps.Provider
import io.github.himanshujain112.skytaps.R

@Composable
private fun ModeTitle(mode: Mode, modifier: Modifier = Modifier, home: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(mode.title, Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold,
            color = Ink, fontSize = 15.sp, lineHeight = 19.sp, maxLines = if (home) 2 else Int.MAX_VALUE,
            autoSize = if (home) TextAutoSize.StepBased(11.sp, 15.sp) else null)
        if (mode.isBeta) {
            Spacer(Modifier.width(8.dp))
            Text("Beta", color = Purple, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.background(Lilac, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
        }
    }
}

@Composable
fun ModeSelector(connection: Connection, home: Boolean = false) {
    val modifier = if (home) Modifier else Modifier.fillMaxWidth()
    Row(modifier.heightIn(min = 48.dp)
        .clickable(enabled = !connection.busy, onClickLabel = "Choose a mode",
            role = Role.Button, onClick = connection.pickMode)
        .padding(horizontal = if (home) 12.dp else 0.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (!home || LocalDensity.current.fontScale <= 1.4f) {
            ModeIcon(connection.mode, if (home) 21.dp else 23.dp)
            Spacer(Modifier.width(9.dp))
        }
        ModeTitle(connection.mode, Modifier.weight(1f, fill = !home), home)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.rotate(if (home) 90f else 0f)) { Glyph(R.drawable.ic_chevron, Subtle, 16) }
    }
}

@Composable
private fun ModeIcon(mode: Mode, size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        when {
            mode == Mode.LOCAL -> Image(painterResource(R.drawable.mark), null, Modifier.requiredSize(size * 1.55f))
            mode.provider == Provider.GEMINI -> Image(painterResource(R.drawable.ic_gemini), null, Modifier.fillMaxSize())
            // OpenAI's artwork includes clear space equal to half of the artboard.
            else -> Image(painterResource(R.drawable.ic_openai), null, Modifier.requiredSize(size * 1.85f))
        }
    }
}

private fun Mode.description(): String = when (this) {
    Mode.SKYDIVE -> "Unofficial integration. Share your screen and voice with ChatGPT. Requires Skydive access."
    Mode.LOCAL -> "Open apps and navigate offline. No account needed."
    Mode.GEMINI_LIVE, Mode.REALTIME -> "Live voice, optional screen images. ${provider.title} API key required."
    Mode.GPT_LIVE -> "Live voice with a separate OpenAI planner. API charges apply."
    Mode.DUPLEX -> "Talk over Gemini’s replies. Connected time is billed."
}

@Composable
internal fun ModeChoices(connection: Connection, choose: (Mode) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (mode in Mode.available) {
            val current = connection.mode == mode
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = if (current) Color(0xFFF4F2FF) else Color.White,
                border = if (current) BorderStroke(1.5.dp, Purple) else BorderStroke(1.dp, Edge)
            ) {
                Row(Modifier.selectable(current, enabled = !connection.busy, role = Role.RadioButton,
                    onClick = { choose(mode) }).padding(horizontal = 14.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ModeIcon(mode, 27.dp)
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ModeTitle(mode, Modifier.weight(1f))
                            if (current) Image(painterResource(R.drawable.ic_selected), null,
                                Modifier.padding(start = 4.dp).size(18.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(mode.description(), color = Subtle, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModePicker(connection: Connection, choose: (Mode) -> Unit, dismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        containerColor = Mist, contentColor = Ink,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(Modifier.padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_layers, size = 22)
                Spacer(Modifier.width(10.dp))
                Text("Choose a mode", fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
            ModeChoices(connection, choose)
        }
    }
}
