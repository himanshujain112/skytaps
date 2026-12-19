package io.github.himanshujain112.skytaps.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.himanshujain112.skytaps.R
import kotlin.math.min

// All artwork is drawn in device-independent coordinates. Scale it as one scene.
@Composable
fun WelcomeArt(modifier: Modifier) {
    val nimbus = painterResource(R.drawable.mark)
    Canvas(modifier.clip(RoundedCornerShape(34.dp)).background(Brush.linearGradient(
        listOf(Color(0xFFE4E5FF), Color(0xFFECEAFF), Color(0xFFDAF5FA))
    ))) {
        val k = min(size.width / 350f, size.height / 260f)
        val point = Offset(175f, 130f)
        for (radius in listOf(76, 108, 143, 182)) {
            drawCircle(Color.White.copy(alpha = .75f), radius * k, style = Stroke(1.4f * k))
        }
        translate(center.x - point.x * k, center.y - point.y * k) {
            scale(k, k, Offset.Zero) {
                rotate(10f, point) {
                    card(117f, 25f, 120f, 215f, 24f, Ink)
                    card(122f, 30f, 110f, 205f, 20f, Color.White, false)
                    card(156f, 35f, 42f, 7f, 4f, Ink, false)
                    for (i in 0..2) {
                        card(133f, 59f + i * 47, 88f, 38f, 11f, if (i == 1) Purple else Mist, false)
                        drawCircle(listOf(Color(0xFFBAB7FF), Color(0xFF9BF7D8), Color(0xFFFFCC93))[i],
                            9f, Offset(149f, 78f + i * 47))
                        card(164f, 72f + i * 47, 44f, 4f, 2f, if (i == 1) Color.White else Color(0xFF989EC3), false)
                        card(164f, 81f + i * 47, 28f, 4f, 2f, Color(0xFFD5D6F3), false)
                    }
                    card(158f, 224f, 37f, 3f, 3f, Ink, false)
                }
                rotate(-9f, Offset(82f, 85f)) {
                    card(25f, 60f, 112f, 50f, 25f, Purple)
                    listOf(7, 15, 28, 17, 9, 23, 32, 12, 18, 7).forEachIndexed { i, h ->
                        drawLine(Color.White, Offset(45f + i * 8, 85f - h / 2), Offset(45f + i * 8, 85f + h / 2),
                            strokeWidth = 4.4f, cap = StrokeCap.Round)
                    }
                }
                rotate(7f, Offset(264f, 68f)) {
                    card(238f, 43f, 51f, 51f, 17f, Color.White)
                    drawCircle(Color(0xFF97F1D1), 16.5f, Offset(263.5f, 68.5f))
                    val tick = Path().apply { moveTo(256f, 69f); lineTo(262f, 74f); lineTo(271f, 63f) }
                    drawPath(tick, Ink, style = Stroke(3.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                val spot = Offset(207f, 133f)
                drawCircle(Color(0x555B55FA), 26f, spot)
                drawCircle(Color.White, 17f, spot, style = Stroke(1.6f))
                val pointer = Path().apply {
                    moveTo(207f, 133f); lineTo(230f, 201f); lineTo(241f, 178f)
                    lineTo(264f, 201f); lineTo(275f, 190f); lineTo(252f, 167f)
                    lineTo(276f, 156f); close()
                }
                drawPath(pointer, Color.White, style = Stroke(9f, join = StrokeJoin.Round))
                drawPath(pointer, Ink)
                translate(2f, 103f) {
                    with(nimbus) { draw(Size(154f, 154f)) }
                }
                drawCircle(Color(0xFF6A69DB), 5f, Offset(301f, 125f))
                drawCircle(Color(0xFF62DCCA), 4f, Offset(104f, 29f))
                drawCircle(Color(0xFFAEA6FE), 5f, Offset(305f, 206f))
            }
        }
    }
}

private fun DrawScope.card(x: Float, y: Float, w: Float, h: Float, r: Float, color: Color, shadow: Boolean = true) {
    if (shadow) drawRoundRect(Color(0x176051A3), Offset(x, y+6f), Size(w, h), CornerRadius(r))
    drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r))
}
