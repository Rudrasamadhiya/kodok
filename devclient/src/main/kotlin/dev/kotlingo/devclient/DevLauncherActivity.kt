package dev.kotlingo.devclient

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.kotlingo.client.FoundServer
import dev.kotlingo.client.LanDiscovery
import dev.kotlingo.client.ServerAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Shown when a development build has no dev server yet, or the developer asks to change it: lists
 * the servers on this Wi-Fi and takes a `kotlingo://` link. The app restarts on the server's code.
 */
class DevLauncherActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var nearby: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val client = DevClient.instance
        val label = applicationInfo.loadLabel(packageManager)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(48), dp(24), dp(24))
        }
        column.addView(
            TextView(this).apply {
                text = "DEVELOPMENT BUILD"
                setTextColor(PURPLE)
                letterSpacing = 0.12f
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
            },
        )
        column.addView(text(label.toString(), 28f, Color.WHITE, bold = true))
        val unreachable = intent.getStringExtra(EXTRA_UNREACHABLE)
        column.addView(
            text(
                if (unreachable != null) "$unreachable doesn't answer: the PC may be on another network now. Pick the dev server again."
                else "Pick the dev server running kotlingo start for this project. The app then runs its code and updates on every save.",
                15f,
                MUTED,
            ),
        )

        column.addView(section("On this network"))
        nearby = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(nearby)
        status = text("Looking for dev servers on this Wi-Fi…", 14f, MUTED)
        column.addView(status)

        column.addView(section("Or enter its link"))
        val link = EditText(this).apply {
            hint = "kotlingo://192.168.1.5:8081"
            setText(client.server?.link.orEmpty())
            setTextColor(Color.WHITE)
            setHintTextColor(MUTED)
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSingleLine()
        }
        column.addView(link)
        column.addView(
            button("Connect") {
                val server = ServerAddress.parse(link.text.toString())
                if (server == null) link.error = "Enter the link kotlingo start printed" else choose(server)
            },
        )

        setContentView(ScrollView(this).apply { setBackgroundColor(BACKGROUND); addView(column) })

        scope.launch {
            LanDiscovery(this@DevLauncherActivity, client.httpClient).servers().collect(::show)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun show(servers: List<FoundServer>) {
        nearby.removeAllViews()
        servers.forEach { found -> nearby.addView(button("${found.info.name}  ·  ${found.server.link}") { choose(found.server) }) }
        status.visibility = if (servers.isEmpty()) TextView.VISIBLE else TextView.GONE
    }

    private fun choose(server: ServerAddress) {
        DevClient.instance.use(server)
        status.visibility = TextView.VISIBLE
        status.text = "Connecting to ${server.link}… the app restarts as soon as its code arrives."
    }

    private fun section(title: String) = text(title.uppercase(), 12f, MUTED, bold = true).apply {
        letterSpacing = 0.1f
        setPadding(0, dp(28), 0, dp(8))
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun button(title: String, onClick: () -> Unit) = Button(this).apply {
        text = title
        isAllCaps = false
        setTextColor(Color.WHITE)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(PURPLE) }
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) }
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        /** The dev server link that stopped answering, when that is why the launcher opened. */
        const val EXTRA_UNREACHABLE = "dev.kotlingo.devclient.UNREACHABLE"
        private val BACKGROUND = Color.rgb(0x0F, 0x0F, 0x11)
        private val PURPLE = Color.rgb(0x7F, 0x52, 0xFF)
        private val MUTED = Color.rgb(0xA3, 0xA2, 0xAC)
    }
}
