package io.github.himanshujain112.skytaps.control

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.core.view.isEmpty
import io.github.himanshujain112.skytaps.R
import io.github.himanshujain112.skytaps.live.ListeningService
import io.github.himanshujain112.skytaps.ui.NimbusView
import io.github.himanshujain112.skytaps.ui.NimbusView.Mood
import kotlin.math.abs
import kotlin.math.roundToInt

/** One focus-free accessory at the edge of the display. Only the bubble and mascot intercept touches. */
internal class FloatingControls(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val ink = Color.rgb(29, 30, 54)
    private val purple = Color.rgb(96, 79, 235)
    private val red = Color.rgb(193, 41, 68)
    private val metrics get() = context.resources.displayMetrics
    private fun dp(n: Int) = (n * metrics.density).roundToInt()
    private fun pill(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(21).toFloat()
        setColor(color)
    }
    private fun params() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }
    private val position = params().apply { x = dp(4); y = dp(110) }
    private var onRight = true
    private val row = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }
    private val nimbus = NimbusView(context)
    private val cursor = ActionCursor(context)
    fun point(bounds: String?, kind: Kind) {
        val target = bounds?.let(Rect::unflattenFromString) ?: return
        cursor.point(target, kind, onRight, position.y + dp(32))
    }
    fun acted() = cursor.performed()
    fun clearPointer() = cursor.hide()
    private val handle = DragHandle(context).apply { addView(nimbus, dp(65), dp(65)) }
    private val bubble = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(7), dp(8), dp(7))
        background = pill(ink)
    }
    private val tail = View(context).apply { setBackgroundColor(ink); rotation = 45f }
    private val outline = View(context).apply {
        background = pill(Color.TRANSPARENT).apply { cornerRadius = dp(6).toFloat(); setStroke(dp(3), purple) }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val label = TextView(context).apply {
        textSize = 15f
        setTextColor(Color.WHITE)
        setPadding(dp(7), dp(4), dp(7), dp(4))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val scroll = ScrollView(context).apply { addView(label) }
    private val menu = LinearLayout(context).apply { gravity = Gravity.CENTER }
    private var folded = true
    private var expanded = false
    private var done: (() -> Unit)? = null
    private val collapse = Runnable {
        if (!expanded && row.isAttachedToWindow && nimbus.mood != Mood.ASKING) {
            folded = true
            positionBubble()
        }
    }

    private fun highlight(bounds: String?) {
        if (outline.parent != null) wm.removeViewImmediate(outline)
        if (bounds == null) return
        val r = Rect.unflattenFromString(bounds) ?: return
        if (r.isEmpty) return
        if (r.height() < metrics.heightPixels * .65 && position.y + dp(190) > r.top && position.y < r.bottom) {
            position.y = if (r.centerY() > metrics.heightPixels / 2) dp(36)
                else (metrics.heightPixels - dp(275)).coerceAtLeast(0)
        }
        wm.addView(outline, params().apply {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            x = r.left
            y = r.top
            width = r.width()
            height = r.height()
        })
    }

    fun hide() {
        clearPointer()
        row.removeCallbacks(collapse)
        expanded = false
        done = null
        highlight(null)
        if (row.parent != null) wm.removeViewImmediate(row)
        bubble.removeAllViews()
    }

    fun idle(speak: () -> Unit, type: () -> Unit, close: () -> Unit) =
        display("Tap Nimbus for controls", Mood.RESTING) {
            icon(R.drawable.ic_mic, "Speak", purple, speak)
            icon(R.drawable.ic_keyboard, "Type a command", ink, type)
            icon(R.drawable.ic_close, "Hide Nimbus", ink, close)
        }

    fun busy(status: String, stop: () -> Unit, bounds: String? = null) = display(status, Mood.THINKING, bounds) {
        if (ListeningService.active.value) button("Pause", purple, ListeningService::pause)
        button("Stop", red, stop)
    }

    fun listening(text: String, stop: () -> Unit) = display(text, Mood.LISTENING) {
        button("Pause", purple, ListeningService::pause)
        button("Stop", red, stop)
    }

    fun paused(resume: () -> Unit, stop: () -> Unit) = display("Paused · Tap Nimbus to resume", Mood.RESTING) {
        button("Resume", purple, resume)
        button("Stop", red, stop)
    }

    fun review(label: String, bounds: String?, allow: () -> Unit, stop: () -> Unit,
        approveLabel: String = "Allow", cancelLabel: String = "Stop") =
        display(label, Mood.ASKING, bounds) {
            button(approveLabel, if (approveLabel == "Delete") red else purple, allow)
            button(cancelLabel, if (cancelLabel == "Keep") purple else red, stop)
        }

    fun result(text: String, done: () -> Unit) {
        display(text, Mood.HAPPY) {}
        this.done = done
    }

    private fun display(message: String?, mood: Mood, bounds: String? = null, actions: LinearLayout.() -> Unit) {
        row.removeCallbacks(collapse)
        done = null
        if (nimbus.mood == Mood.ASKING || mood == Mood.ASKING || mood == Mood.RESTING || mood == Mood.HAPPY)
            expanded = mood == Mood.ASKING
        val refreshActions = menu.isEmpty() || nimbus.mood != mood || mood == Mood.ASKING
        highlight(bounds)
        nimbus.mood = mood
        folded = false
        handle.contentDescription = if (expanded) "Nimbus, hide controls" else "Nimbus, show controls"
        if (scroll.parent == null) {
            bubble.addView(scroll)
            bubble.addView(menu, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        label.text = message
        val width = dp(222).coerceAtMost((metrics.widthPixels - dp(116)).coerceAtLeast(dp(120)))
        label.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST), 0)
        scroll.layoutParams = LinearLayout.LayoutParams(label.measuredWidth, label.measuredHeight.coerceAtMost(dp(136)))
        if (mood == Mood.LISTENING) scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        else scroll.scrollTo(0, 0)
        if (refreshActions) {
            menu.removeAllViews()
            menu.actions()
        }
        menu.visibility = if (expanded) View.VISIBLE else View.GONE
        positionBubble()
        if (mood != Mood.ASKING && mood != Mood.THINKING) row.postDelayed(collapse, 5000)
    }

    private fun positionBubble() {
        // Keep the mascot attached while dragging so Android keeps dispatching touch events.
        if (handle.parent == null) row.addView(handle, dp(65), dp(65))
        if (folded || (row.indexOfChild(bubble) == 0) != onRight) {
            row.removeView(tail)
            row.removeView(bubble)
        }
        if (!folded && bubble.parent == null) {
            row.addView(tail, if (onRight) 0 else 1, LinearLayout.LayoutParams(dp(12), dp(12)).apply {
                if (onRight) leftMargin = -dp(7) else rightMargin = -dp(7)
            })
            row.addView(bubble, if (onRight) 0 else 2)
        }
        position.gravity = Gravity.TOP or if (onRight) Gravity.END else Gravity.START
        if (row.parent == null) wm.addView(row, position) else wm.updateViewLayout(row, position)
    }

    private fun LinearLayout.icon(icon: Int, label: String, color: Int, action: () -> Unit) {
        addView(ImageButton(context).apply {
            background = pill(color)
            setImageResource(icon)
            contentDescription = label
            setOnClickListener { action() }
        }, dp(48), dp(48))
    }

    private fun LinearLayout.button(title: String, color: Int, action: () -> Unit) {
        addView(TextView(context).apply {
            background = pill(color)
            setTextColor(Color.WHITE)
            text = title
            textSize = 15f
            gravity = Gravity.CENTER
            setOnClickListener { isEnabled = false; action() }
        }, LinearLayout.LayoutParams(dp(81), dp(48)).apply { marginStart = dp(4) })
    }

    private inner class DragHandle(context: Context) : FrameLayout(context) {
        private var startX = 0f
        private var startY = 0f
        private var startTop = 0
        private var moved = false
        init { isClickable = true }

        override fun performClick(): Boolean {
            super.performClick()
            row.removeCallbacks(collapse)
            done?.invoke()
            if (!row.isAttachedToWindow) return true
            folded = false
            expanded = !expanded
            menu.visibility = if (expanded) VISIBLE else GONE
            contentDescription = if (expanded) "Nimbus, hide controls" else "Nimbus, show controls"
            positionBubble()
            if (!expanded) row.postDelayed(collapse, 3000)
            return true
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    row.removeCallbacks(collapse)
                    startX = event.rawX
                    startY = event.rawY
                    startTop = position.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && abs(event.rawX - startX) < dp(5) && abs(event.rawY - startY) < dp(5)) return true
                    moved = true
                    position.y = (startTop + event.rawY - startY).roundToInt()
                        .coerceIn(0, (metrics.heightPixels - row.height).coerceAtLeast(0))
                    val right = event.rawX > metrics.widthPixels / 2
                    if (right != onRight) {
                        onRight = right
                        positionBubble()
                    } else wm.updateViewLayout(row, position)
                }
                MotionEvent.ACTION_UP -> if (!moved) performClick()
            }
            return true
        }
    }
}
