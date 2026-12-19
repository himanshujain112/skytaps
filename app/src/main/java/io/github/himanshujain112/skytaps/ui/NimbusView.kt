package io.github.himanshujain112.skytaps.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import androidx.core.graphics.withSave
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** Shared by the home screen and the floating accessibility controls. */
class NimbusView(context: Context) : View(context) {
    enum class Mood { RESTING, LISTENING, THINKING, ASKING, HAPPY }

    var mood = Mood.RESTING
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val outline = Color.rgb(54, 44, 127)
    private val face = Color.rgb(37, 33, 90)
    private val mint = Color.rgb(134, 255, 223)
    private val blush = Color.rgb(255, 170, 188)

    // Keep the resting silhouette in sync with the 108-unit launcher foreground.
    private val fluff = Path().apply {
        moveTo(34f, 86f)
        cubicTo(20f, 89f, 10f, 79f, 10f, 65f)
        cubicTo(10f, 56f, 14f, 49f, 21f, 46f)
        cubicTo(22f, 35f, 31f, 29f, 41f, 31f)
        cubicTo(51f, 13f, 78f, 19f, 80f, 40f)
        cubicTo(91f, 41f, 98f, 51f, 98f, 64f)
        cubicTo(98f, 79f, 87f, 89f, 73f, 86f)
        cubicTo(63f, 95f, 44f, 95f, 34f, 86f)
        close()
    }
    private val cloud = LinearGradient(54f, 42f, 54f, 93f, Color.WHITE, Color.rgb(211, 213, 255), Shader.TileMode.CLAMP)
    private val band = Path().apply { moveTo(14f, 58f); cubicTo(12f, -1f, 96f, -1f, 94f, 58f) }
    private val cups = LinearGradient(8f, 48f, 17f, 73f, Color.rgb(158, 149, 255),
        Color.rgb(92, 70, 224), Shader.TileMode.CLAMP)
    private val smile = Path().apply { moveTo(47f, 66f); cubicTo(50f, 73f, 58f, 73f, 61f, 66f) }

    private val weights = FloatArray(Mood.entries.size)
    private var previousTime = 0L
    private var visible = false
    private var framePending = false
    private val frame = Runnable {
        framePending = false
        invalidate()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visible = isVisible
        if (isVisible) invalidate() else stopFrames()
    }

    override fun onDetachedFromWindow() {
        stopFrames()
        super.onDetachedFromWindow()
    }

    private fun stopFrames() {
        visible = false
        removeCallbacks(frame)
        framePending = false
        previousTime = 0L
    }

    private fun paint(color: Int, line: Float = 0f, gradient: Shader? = null): Paint = pen.apply {
        shader = gradient
        this.color = color
        style = if (line > 0) Paint.Style.STROKE else Paint.Style.FILL
        strokeWidth = line
    }

    override fun onDraw(canvas: Canvas) = canvas.withSave {
        val animate = visible && ValueAnimator.areAnimatorsEnabled()
        val time = if (animate) drawingTime else 0L
        // Ease from the current pose even if listening and thinking switch mid-transition.
        val blend = if (!animate || previousTime == 0L) 1f else 1f - exp((previousTime - time) / 85f)
        previousTime = time
        for (i in weights.indices) {
            val target = if (i == mood.ordinal) 1f else 0f
            val delta = target - weights[i]
            weights[i] = if (abs(delta) < .002f) target else weights[i] + delta * blend
        }
        val listening = weights[Mood.LISTENING.ordinal]
        val thinking = weights[Mood.THINKING.ordinal]
        val asking = weights[Mood.ASKING.ordinal]
        val happy = weights[Mood.HAPPY.ordinal]
        val breath = sin(time % 4400L * (2 * Math.PI / 4400)).toFloat()
        val beat = sin(time % 840L * (2 * Math.PI / 840)).toFloat()
        val cycle = time % 10300L
        val blinkDistance = min(abs(cycle - 3700L), abs(cycle - 9450L))
        val blink = (1f - blinkDistance / 105f).coerceAtLeast(0f)
        if (animate && !framePending) {
            // Let slow breaths run at a lower cadence, especially in the persistent overlay.
            val idle = weights[Mood.RESTING.ordinal] > .99f && blinkDistance > 165L
            framePending = true
            postOnAnimationDelayed(frame, if (idle) 36L else 0L)
        }

        val unit = min(width, height) / 108f
        translate(width / 2f, height / 2f)
        scale(unit, unit)
        translate(-54f, -54f - 1.45f * breath - 1.7f * happy * beat)
        rotate(-7f * asking + 3f * thinking + 1.5f * happy * beat, 54f, 54f)
        scale(1f + .005f * breath, 1f + .014f * breath + .012f * listening * beat, 54f, 78f)

        drawPath(band, paint(Color.WHITE, 13f))
        drawPath(band, paint(outline, 9f))
        drawPath(band, paint(Color.rgb(146, 130, 255), 4f))
        drawPath(fluff, paint(Color.WHITE, 8f))
        drawPath(fluff, paint(Color.WHITE, gradient = cloud))
        drawPath(fluff, paint(outline, 3.4f))
        for (side in 0..1) {
            withSave {
                if (side == 1) scale(-1f, 1f, 54f, 54f)
                rotate(7f, 13f, 61f)
                drawRoundRect(5f, 47f, 21f, 75f, 8f, 8f, paint(Color.WHITE, 7f))
                drawRoundRect(5f, 47f, 21f, 75f, 8f, 8f, paint(Color.WHITE, gradient = cups))
                drawRoundRect(5f, 47f, 21f, 75f, 8f, 8f, paint(outline, 3.5f))
                drawLine(12f, 54f, 12f, 60f + listening * (6f + 3f * beat), paint(mint, 3.5f))
            }
            val x = (if (side == 0) 39f else 69f) + thinking * (2f + 1.4f * breath)
            val y = 55f - 3f * thinking - (if (side == 1) 2f * asking else 0f)
            val cheek = if (side == 0) 31.5f else 76.5f
            drawOval(cheek - 5.5f, 64f, cheek + 5.5f, 70f, paint(blush))
            val open = (1f - blink) * (1f - happy)
            val radius = 1.7f + open * (5.6f + listening)
            drawOval(x - 5f, y - radius, x + 5f, y + radius, paint(face).apply { alpha = opacity(1f - happy) })
            if (open > .45f) drawCircle(x - 1.4f, y - radius * .4f, 1.8f * open, paint(Color.WHITE))
            if (happy > 0f) drawArc(x - 5f, y - 2f, x + 5f, y + 7f, 195f, 150f, false,
                paint(face, 3.8f).apply { alpha = opacity(happy) })
        }

        val smiling = 1f - thinking - asking
        withSave {
            scale(1f + .18f * happy, 1f + .24f * happy, 54f, 66f)
            drawPath(smile, paint(face, 3.7f).apply { alpha = opacity(smiling) })
        }
        if (asking > 0f) drawOval(50.5f, 65f, 57.5f, 73f, paint(face).apply { alpha = opacity(asking) })
        if (thinking > 0f) {
            for (i in -1..1) {
                val lift = if (animate) 2f * sin(time / 155.0 - i * 1.6).toFloat() else 0f
                drawCircle(54f + i * 6f, 68f - lift, 2.1f, paint(face).apply { alpha = opacity(thinking) })
            }
        }
    }

    private fun opacity(value: Float) = (255f * value).toInt().coerceIn(0, 255)
}
