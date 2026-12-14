package dev.kotlingo.devclient

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Kotlin Go's tools pill in the development build: reload on top, the menu below, floating at the right
 * edge of every screen and dragged anywhere. Plain views, drawn here, so the app's own libraries don't matter.
 */
internal object ToolsPill {

    /** Puts the pill on [activity], once. */
    fun attach(activity: Activity, onReload: () -> Unit, onMenu: () -> Unit) {
        val root = activity.window?.decorView as? ViewGroup ?: return
        if (root.findViewWithTag<View>(TAG) != null) return
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val pill = LinearLayout(activity).apply {
            tag = TAG
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            elevation = dp(8).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.argb(200, 24, 24, 28))
                setStroke(dp(1), Color.argb(70, 255, 255, 255))
            }
            setPadding(0, dp(4), 0, dp(4))
            addView(Glyph(activity, Glyph.Kind.Reload), LinearLayout.LayoutParams(dp(40), dp(40)))
            addView(View(activity).apply { setBackgroundColor(Color.argb(60, 255, 255, 255)) }, LinearLayout.LayoutParams(dp(18), dp(1)))
            addView(Glyph(activity, Glyph.Kind.More), LinearLayout.LayoutParams(dp(40), dp(40)))
        }
        val params = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.END
            topMargin = (activity.resources.displayMetrics.heightPixels * 0.38f).toInt()
            marginEnd = dp(10)
        }
        root.addView(pill, params)
        draggable(pill, dp(8)) { y -> if (y < pill.height / 2) onReload() else onMenu() }
    }

    /** Takes the pill off [activity], when the tools button is turned off. */
    fun detach(activity: Activity) {
        val root = activity.window?.decorView as? ViewGroup ?: return
        root.findViewWithTag<View>(TAG)?.let(root::removeView)
    }

    /** Dragging moves [pill]; a tap, which barely moves, goes to [onTap] with where in the pill it landed. */
    @SuppressLint("ClickableViewAccessibility")
    private fun draggable(pill: View, slop: Int, onTap: (Float) -> Unit) {
        var downX = 0f
        var downY = 0f
        var moved = false
        pill.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX - view.translationX
                    downY = event.rawY - view.translationY
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (moved || abs(dx - view.translationX) > slop || abs(dy - view.translationY) > slop) {
                        moved = true
                        view.translationX = dx
                        view.translationY = dy
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap(event.y)
            }
            true
        }
    }

    private const val TAG = "kotlingo-tools-pill"

    /** The pill's two icons, drawn in white: the reload ring with its arrow, and three dots. */
    private class Glyph(context: Context, private val kind: Kind) : View(context) {
        enum class Kind { Reload, More }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 2f * resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = width * 0.2f
            when (kind) {
                Kind.Reload -> {
                    paint.style = Paint.Style.STROKE
                    canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -60f, 300f, false, paint)
                    // The arrow head at the arc's open end, pointing along it.
                    val tipX = cx + r * 0.5f
                    val tipY = cy - r * 0.866f
                    paint.style = Paint.Style.FILL
                    canvas.drawPath(
                        Path().apply {
                            moveTo(tipX + r * 0.55f, tipY - r * 0.1f)
                            lineTo(tipX - r * 0.15f, tipY - r * 0.55f)
                            lineTo(tipX - r * 0.05f, tipY + r * 0.35f)
                            close()
                        },
                        paint,
                    )
                }
                Kind.More -> {
                    paint.style = Paint.Style.FILL
                    val dot = r * 0.22f
                    for (i in -1..1) canvas.drawCircle(cx + i * r * 0.8f, cy, dot, paint)
                }
            }
        }
    }
}
