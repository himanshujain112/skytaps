package io.github.himanshujain112.skytaps.control

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import kotlin.math.roundToInt

/** A small, non-interactive accessibility window. Its tip follows the actual target bounds. */
internal class ActionCursor(context: Context) : View(context) {
    private val manager = context.getSystemService(WindowManager::class.java)
    private val density = resources.displayMetrics.density
    private fun pixels(dp: Int) = (dp * density).roundToInt()
    private val params = WindowManager.LayoutParams(
        pixels(72), pixels(72), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).also {
        @Suppress("RtlHardcoded")
        it.gravity = Gravity.TOP or Gravity.LEFT
    }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val arrow = Path().apply {
        moveTo(0f, 0f)
        lineTo(6f, 27f)
        lineTo(12f, 19f)
        lineTo(21f, 29f)
        lineTo(26f, 24f)
        lineTo(17f, 15f)
        lineTo(27f, 12f)
        close()
    }
    private var animation: ValueAnimator? = null
    // addView registers the window synchronously. isAttachedToWindow can stay false
    // until the first traversal, after ValueAnimator's first callback.
    private var registered = false
    private var pulse = 0f
    private var xPos = -1f
    private var yPos = -1f
    private var endX = 0f
    private var endY = 0f
    private var scrollBy = 0f
    private val remove = Runnable { hide() }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun point(bounds: Rect, kind: Kind, fromRight: Boolean, fromY: Int) {
        val display = resources.displayMetrics
        val target = Rect(bounds)
        if (!target.intersect(0, 0, display.widthPixels, display.heightPixels)) return
        removeCallbacks(remove)
        animation?.cancel()
        val startX = if (xPos < 0) (if (fromRight) display.widthPixels.toFloat() else 0f) else xPos
        val startY = if (yPos < 0) fromY.toFloat() else yPos
        scrollBy = when (kind) {
            Kind.UP -> target.height() * .36f
            Kind.DOWN -> -target.height() * .36f
            else -> 0f
        }
        endX = target.exactCenterX()
        endY = target.exactCenterY() - scrollBy / 2f
        alpha = 1f
        pulse = 0f
        moveTo(startX, startY)
        animation = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 155
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val lift = 4 * t * (1 - t) * pixels(20)
                moveTo(startX + (endX - startX) * t, startY + (endY - startY) * t - lift)
            }
            start()
        }
    }

    fun performed() {
        if (!registered) return
        animation?.cancel()
        animation = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 385
            addUpdateListener {
                pulse = it.animatedValue as Float
                moveTo(endX, endY + scrollBy * pulse)
                alpha = ((1f - pulse) * 4f).coerceAtMost(1f)
            }
            start()
        }
        removeCallbacks(remove)
        postDelayed(remove, 420)
    }

    private fun moveTo(x: Float, y: Float) {
        xPos = x
        yPos = y
        params.x = x.roundToInt() - pixels(32)
        params.y = y.roundToInt() - pixels(32)
        if (registered) manager.updateViewLayout(this, params) else {
            manager.addView(this, params)
            registered = true
        }
        invalidate()
    }

    fun hide() {
        animation?.cancel()
        animation = null
        removeCallbacks(remove)
        if (registered) {
            manager.removeViewImmediate(this)
            registered = false
        }
        xPos = -1f
        yPos = -1f
    }

    override fun onDetachedFromWindow() {
        animation?.cancel()
        registered = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.translate(pixels(32).toFloat(), pixels(32).toFloat())
        canvas.scale(density, density)
        ink.style = Paint.Style.FILL
        ink.color = Color.argb((80 * (1 - pulse)).toInt(), 115, 85, 255)
        canvas.drawCircle(0f, 0f, 9 + pulse * 21, ink)
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 2f
        ink.color = Color.argb((220 * (1 - pulse)).toInt(), 109, 241, 202)
        canvas.drawCircle(0f, 0f, 9 + pulse * 21, ink)
        ink.strokeWidth = 4f
        ink.color = Color.WHITE
        canvas.drawPath(arrow, ink)
        ink.color = Color.rgb(83, 54, 218)
        ink.style = Paint.Style.FILL
        canvas.drawPath(arrow, ink)
    }
}
