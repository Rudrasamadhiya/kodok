package dev.kotlingo.devclient

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The development build's menu, laid out like Kotlin Go's: the app and where it runs at the top, Reload
 * and the dev servers as two big buttons, then the rest in a group, in a sheet rising from the bottom.
 * Plain views, drawn here, so the app's own libraries and theme don't matter.
 */
internal class DevMenuSheet(private val activity: Activity) {

    /** One row of the group: what it says, and what tapping it does. */
    class Action(val label: String, val run: () -> Unit)

    private val density = activity.resources.displayMetrics.density
    private val dark = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val surface = if (dark) Color.rgb(28, 27, 31) else Color.rgb(250, 248, 252)
    private val tile = if (dark) Color.rgb(43, 41, 48) else Color.rgb(236, 233, 240)
    private val text = if (dark) Color.rgb(230, 225, 229) else Color.rgb(28, 27, 31)
    private val muted = if (dark) Color.rgb(202, 196, 208) else Color.rgb(73, 69, 79)

    private fun dp(value: Int) = (value * density).toInt()

    fun show(status: String, about: String, onReload: () -> Unit, onServers: () -> Unit, serversLabel: String, actions: List<Action>) {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        fun closing(action: () -> Unit): () -> Unit = { dialog.dismiss(); action() }

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(24))
            addView(handle())
            addView(header(status) { dialog.dismiss() }, margins(top = 12))
            addView(
                LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(bigAction("↻", "Reload", closing(onReload)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(View(activity), LinearLayout.LayoutParams(dp(12), 1))
                    addView(bigAction("⇄", serversLabel, closing(onServers)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                },
                margins(top = 20),
            )
            if (actions.isNotEmpty()) {
                addView(sectionTitle("Tools"), margins(top = 20))
                addView(group(actions.map { it.label to closing(it.run) }), margins(top = 8))
            }
            addView(sectionTitle("This build"), margins(top = 20))
            addView(
                label(about, 14f, muted).apply { setLineSpacing(dp(4).toFloat(), 1f) },
                margins(top = 8),
            )
            addView(
                label("Close", 15f, text, bold = true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(14), 0, dp(14))
                    background = pressable(Color.TRANSPARENT, 12)
                    setOnClickListener { dialog.dismiss() }
                },
                margins(top = 16),
            )
        }
        val sheet = ScrollView(activity).apply {
            background = GradientDrawable().apply {
                setColor(surface)
                val radius = dp(28).toFloat()
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            addView(content)
        }
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            // Rises from the bottom and sinks back, as a bottom sheet does.
            setWindowAnimations(android.R.style.Animation_InputMethod)
        }
        dialog.show()
    }

    private fun handle() = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(
            View(activity).apply { background = rounded(muted and 0x66FFFFFF, 2) },
            LinearLayout.LayoutParams(dp(32), dp(4)),
        )
    }

    private fun header(status: String, onClose: () -> Unit) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(
            ImageView(activity).apply {
                setImageDrawable(activity.applicationInfo.loadIcon(activity.packageManager))
                clipToOutline = true
                background = rounded(tile, 14)
            },
            LinearLayout.LayoutParams(dp(52), dp(52)),
        )
        addView(
            LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(activity.applicationInfo.loadLabel(activity.packageManager).toString(), 20f, text, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                addView(label(status, 14f, muted).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14) },
        )
        addView(
            label("✕", 18f, muted).apply {
                gravity = Gravity.CENTER
                contentDescription = "Close the menu"
                background = pressable(Color.TRANSPARENT, 20)
                setOnClickListener { onClose() }
            },
            LinearLayout.LayoutParams(dp(40), dp(40)),
        )
    }

    private fun bigAction(icon: String, name: String, onClick: () -> Unit) = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = pressable(tile, 16)
        addView(label(icon, 20f, text))
        addView(
            label(name, 16f, text, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(10) },
        )
        setOnClickListener { onClick() }
    }

    private fun group(rows: List<Pair<String, () -> Unit>>) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(tile, 16)
        clipToOutline = true
        rows.forEachIndexed { index, (name, run) ->
            if (index > 0) addView(View(activity).apply { setBackgroundColor(muted and 0x33FFFFFF) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            addView(
                label(name, 16f, text).apply {
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    background = pressable(tile, 0)
                    setOnClickListener { run() }
                },
            )
        }
    }

    private fun sectionTitle(title: String) = label(title, 14f, muted, bold = true)

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    /** [color], rounded, with the ripple a tap shows. */
    private fun pressable(color: Int, radius: Int) =
        RippleDrawable(ColorStateList.valueOf(muted and 0x33FFFFFF), rounded(color, radius), rounded(Color.WHITE, radius))

    private fun margins(top: Int) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }
}
