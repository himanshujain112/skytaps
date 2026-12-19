package io.github.himanshujain112.skytaps.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.himanshujain112.skytaps.R

val Ink = Color(0xFF181A36)
val Subtle = Color(0xFF5D637D)
val Purple = Color(0xFF5544DC)
val Mist = Color(0xFFF7F8FE)
val Lilac = Color(0xFFEBEAFF)
val Edge = Color(0xFFE3E5F2)
val Good = Color(0xFF087C54)
val Bad = Color(0xFFBD3047)
val Violet = Brush.linearGradient(listOf(Color(0xFF796EFF), Color(0xFF4836D7)))

@Composable
fun SkyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Purple, onPrimary = Color.White, primaryContainer = Lilac,
            background = Mist, surface = Color.White, onSurface = Ink,
            onBackground = Ink, outline = Edge, error = Bad
        ), content = content
    )
}

@Composable
fun Glyph(@DrawableRes icon: Int, tint: Color = Purple, size: Int = 23, label: String? = null) {
    Icon(painterResource(icon), label, Modifier.size(size.dp), tint)
}

@Composable
fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(37.dp).clip(RoundedCornerShape(12.dp)).background(Violet), Alignment.Center) {
            Image(painterResource(R.drawable.mark), null, Modifier.requiredSize(48.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text("Skytaps", color = Ink, autoSize = TextAutoSize.StepBased(12.sp, 22.sp), maxLines = 1,
            letterSpacing = (-0.8).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Heading(text: String) {
    Text(text, color = Ink, fontSize = 33.sp, lineHeight = 38.sp,
        letterSpacing = (-1.1).sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Body(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Subtle, fontSize = 16.sp, lineHeight = 24.sp)
}

@Composable
fun Primary(text: String, enabled: Boolean = true, icon: Int? = R.drawable.ic_arrow, click: () -> Unit) {
    Button(onClick = click, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
        shape = RoundedCornerShape(19.dp)) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        if (icon != null) {
            Spacer(Modifier.width(12.dp))
            Glyph(icon, Color.White, 20)
        }
    }
}

@Composable
fun Status(active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(if (active) Color(0xFF08AC75) else Color(0xFFE3445C), CircleShape))
        Text(if (active) "Active" else "Inactive", color = if (active) Good else Bad,
            fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
