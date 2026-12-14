package dev.kotlingo.devclient

import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * The development build's menu, laid out like Kotlin Go's and Expo's: Kotlin Go's mark, the app and where
 * it runs, Reload and the dev servers as two big buttons, the tools with their switches, where it is
 * connected, and the system, in a sheet rising from the bottom. Plain views, drawn here, so the app's own
 * libraries and theme don't matter.
 */
internal class DevMenuSheet(private val activity: Activity) {

    /** One row of the Tools group: a tap that does something, or a switch. */
    sealed interface Tool {
        val label: String

        /** A one-character glyph at the row's start. */
        val icon: String

        class Action(override val icon: String, override val label: String, val run: () -> Unit) : Tool

        /** [enabled] false keeps it as it is: one way to open the menu always stays on. */
        class Toggle(override val icon: String, override val label: String, val checked: Boolean, val enabled: Boolean, val onChange: (Boolean) -> Unit) : Tool
    }

    class Content(
        val status: String,
        val onReload: () -> Unit,
        val serversLabel: String,
        val onServers: () -> Unit,
        val tools: List<Tool>,
        /** The dev server's link; null when none is picked. */
        val connectedTo: String?,
        /** Label and value: the build, Kotlin Go's SDK, the device. */
        val system: List<Pair<String, String>>,
    )

    private val density = activity.resources.displayMetrics.density
    private val dark = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private val surface = if (dark) Color.rgb(28, 27, 31) else Color.rgb(250, 248, 252)
    private val tile = if (dark) Color.rgb(43, 41, 48) else Color.rgb(236, 233, 240)
    private val text = if (dark) Color.rgb(230, 225, 229) else Color.rgb(28, 27, 31)
    private val muted = if (dark) Color.rgb(202, 196, 208) else Color.rgb(73, 69, 79)
    private val accent = Color.rgb(127, 82, 255)

    private fun dp(value: Int) = (value * density).toInt()

    fun show(content: Content) {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        fun closing(action: () -> Unit): () -> Unit = { dialog.dismiss(); action() }

        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), dp(24))
            addView(handle())
            addView(brand(), margins(top = 12))
            addView(header(content.status) { dialog.dismiss() }, margins(top = 14))
            addView(
                LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(bigAction("↻", "Reload", closing(content.onReload)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(View(activity), LinearLayout.LayoutParams(dp(12), 1))
                    addView(bigAction("⇄", content.serversLabel, closing(content.onServers)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                },
                margins(top = 20),
            )
            addView(sectionTitle("Tools"), margins(top = 22))
            addView(tools(content.tools, ::closing), margins(top = 8))
            content.connectedTo?.let { link -> addView(connectedTo(link), margins(top = 16)) }
            addView(sectionTitle("System"), margins(top = 22))
            addView(system(content.system), margins(top = 8))
            addView(
                label("Close", 15f, text, bold = true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(14), 0, dp(14))
                    background = pressable(Color.TRANSPARENT, 12)
                    setOnClickListener { dialog.dismiss() }
                },
                margins(top = 12),
            )
        }
        val sheet = ScrollView(activity).apply {
            background = GradientDrawable().apply {
                setColor(surface)
                val radius = dp(28).toFloat()
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            addView(column)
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
        addView(View(activity).apply { background = rounded(muted and 0x66FFFFFF, 2) }, LinearLayout.LayoutParams(dp(32), dp(4)))
    }

    /** Kotlin Go's rocket and name: what runs this build, above the app it runs. */
    private fun brand() = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(activity).apply { setImageResource(R.drawable.kotlingo_mark) }, LinearLayout.LayoutParams(dp(24), dp(24)))
        addView(
            label("Kotlin Go", 14f, text, bold = true),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) },
        )
        addView(
            label("Development build", 12f, accent, bold = true).apply {
                setPadding(dp(8), dp(2), dp(8), dp(2))
                background = rounded(accent and 0x33FFFFFF, 8)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) },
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

    private fun tools(tools: List<Tool>, closing: (() -> Unit) -> () -> Unit) = group(
        tools.map { tool ->
            when (tool) {
                is Tool.Action -> LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    background = pressable(tile, 0)
                    addView(glyph(tool.icon))
                    addView(label(tool.label, 16f, text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val run = closing(tool.run)
                    setOnClickListener { run() }
                }
                is Tool.Toggle -> LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(16), dp(8), dp(12), dp(8))
                    addView(glyph(tool.icon))
                    addView(label(tool.label, 16f, if (tool.enabled) text else muted), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(
                        Switch(activity).apply {
                            isChecked = tool.checked
                            isEnabled = tool.enabled
                            setOnCheckedChangeListener { _, on -> tool.onChange(on) }
                        },
                    )
                }
            }
        },
    )

    /** A tool row's icon, in a fixed width so the labels line up. */
    private fun glyph(icon: String) = label(icon, 18f, muted).apply {
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(24), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(14) }
    }

    private fun connectedTo(link: String) = group(
        listOf(
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(10), dp(8), dp(10))
                addView(
                    LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(label("Connected to", 12f, muted))
                        addView(label(link, 16f, text))
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                )
                addView(copyButton("⧉", "the link", link).apply { textSize = 20f; setTextColor(muted); contentDescription = "Copy the link" })
            },
        ),
    )

    private fun system(lines: List<Pair<String, String>>) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        lines.forEach { (name, value) ->
            addView(View(activity).apply { setBackgroundColor(muted and 0x33FFFFFF) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            addView(
                LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(12), 0, dp(12))
                    addView(label(name, 15f, text), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(label(value, 15f, muted).apply { gravity = Gravity.END })
                },
            )
        }
        addView(copyButton("Copy system info", "system info", lines.joinToString("\n") { "${it.first}: ${it.second}" }).apply { setPadding(0, dp(10), dp(12), dp(10)) })
    }

    private fun copyButton(title: String, what: String, value: String) = label(title, 14f, accent, bold = true).apply {
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = pressable(Color.TRANSPARENT, 12)
        setOnClickListener {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(what, value))
            Toast.makeText(activity, "Copied $what", Toast.LENGTH_SHORT).show()
        }
    }

    private fun group(rows: List<View>) = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(tile, 16)
        clipToOutline = true
        rows.forEachIndexed { index, row ->
            if (index > 0) addView(View(activity).apply { setBackgroundColor(muted and 0x33FFFFFF) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            addView(row)
        }
    }

    private fun sectionTitle(title: String) = label(title.uppercase(), 12f, muted, bold = true).apply { letterSpacing = 0.1f }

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
