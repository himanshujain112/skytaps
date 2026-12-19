package io.github.himanshujain112.skytaps.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

/** The sound waves frame Nimbus without adding another animation to its idle breathing. */
internal fun Modifier.nimbusBackdrop() = drawWithCache {
    val unit = size.minDimension / 360f
    val halo = Brush.radialGradient(listOf(Color(0xFFCEC9FF), Color(0xFFE7E4FF), Mist), radius = 176 * unit)
    val foot = Offset(size.width / 2f, size.height / 2f + 101 * unit)
    val shade = Brush.radialGradient(listOf(Color(0x336456C8), Color(0x006456C8)), foot, 74 * unit)
    val wave = floatArrayOf(10f, 27f, 49f, 22f, 35f, 15f, 7f)
    val outline = Stroke(1.dp.toPx())
    onDrawBehind {
        if (unit == 0f) return@onDrawBehind
        drawCircle(halo, 176 * unit)
        drawCircle(Color(0xFFF9F9FF), 122 * unit, style = outline)
        drawCircle(Color(0xFFE1DFFC), 144 * unit, style = outline)
        drawCircle(Color(0xFF8F80F9), 4 * unit, center + Offset(92f, -111f) * unit)
        drawCircle(Color(0xFF64D7C6), 5 * unit, center + Offset(-91f, 81f) * unit)
        scale(1f, .14f, foot) { drawCircle(shade, 74 * unit, foot) }
        for (i in wave.indices) {
            val x = (123 + 8 * i) * unit
            val dy = wave[i] * .5f * unit
            val ink = Purple.copy(alpha = .62f - i * .075f)
            for (sign in -1..1 step 2) {
                val mid = center + Offset(sign * x, 0f)
                drawLine(ink, mid - Offset(0f, dy), mid + Offset(0f, dy), 4f * unit, StrokeCap.Round)
            }
        }
    }
}
