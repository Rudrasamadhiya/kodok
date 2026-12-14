package dev.kotlingo.devclient

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import dev.kotlingo.client.FoundServer
import dev.kotlingo.client.LanDiscovery
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.protocol.URL_SCHEME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The development build's launcher, in Kotlin Go's look: the app opens on it until it runs the dev
 * server's code, as Expo's development builds do. Two ways on: connect to `kotlingo start` for this app
 * (found on the Wi-Fi, typed, or from the terminal's QR code), or run the saved version without the PC.
 */
class DevLauncherActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client get() = DevClient.instance
    private lateinit var statusCard: LinearLayout
    private lateinit var nearby: LinearLayout
    private lateinit var nearbyEmpty: TextView
    private lateinit var linkField: EditText
    private val onLink: (DevClient.Link) -> Unit = ::showLink

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(28))
        }

        // What runs this build, above the app it runs: Kotlin Go's rocket and name.
        column.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(18))
                addView(ImageView(this@DevLauncherActivity).apply { setImageResource(R.drawable.kotlingo_mark) }, LinearLayout.LayoutParams(dp(28), dp(28)))
                addView(text("Kotlin Go", 16f, Color.WHITE, bold = true).apply { setPadding(dp(8), 0, 0, 0) })
            },
        )

        // The app, as on Kotlin Go's project cards: its icon, its name, and what this is.
        column.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    ImageView(this@DevLauncherActivity).apply {
                        setImageDrawable(applicationInfo.loadIcon(packageManager))
                        clipToOutline = true
                        background = rounded(SURFACE, 16)
                    },
                    LinearLayout.LayoutParams(dp(56), dp(56)),
                )
                addView(
                    LinearLayout(this@DevLauncherActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(14), 0, 0, 0)
                        addView(text(applicationInfo.loadLabel(packageManager).toString(), 24f, Color.WHITE, bold = true))
                        addView(chip("DEVELOPMENT BUILD"))
                    },
                )
            },
        )

        statusCard = card().also(column::addView)

        column.addView(section("Dev servers for this app"))
        nearby = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(nearby)
        nearbyEmpty = text("Looking on this Wi-Fi… Run kotlingo start in the app's project on your PC.", 14f, MUTED)
        column.addView(nearbyEmpty)

        column.addView(section("Or its link"))
        linkField = EditText(this).apply {
            hint = "kotlingo://192.168.1.5:8081"
            setText(incomingLink() ?: client.server?.link.orEmpty())
            setTextColor(Color.WHITE)
            setHintTextColor(MUTED)
            background = rounded(SURFACE, 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSingleLine()
            setOnEditorActionListener { _, _, _ -> connectTyped(); true }
        }
        column.addView(linkField)
        column.addView(button("Connect", PURPLE) { connectTyped() })
        column.addView(text("Or scan the terminal's QR code with the phone's camera.", 13f, MUTED))

        // The second way: no PC at all.
        column.addView(section("Without the PC"))
        column.addView(
            card().apply {
                val saved = client.savedAt
                addView(text("Run the saved version", 16f, Color.WHITE, bold = true))
                addView(
                    text(
                        if (saved != null) "Saved ${DateUtils.getRelativeTimeSpanString(saved)}. Save a newer one from the tools menu, or type s in kotlingo start."
                        else "Nothing saved yet: runs the code built into this APK. Save a version from the tools menu, or type s in kotlingo start.",
                        13f,
                        MUTED,
                    ),
                )
                addView(button("Run it", SURFACE_HIGH) { client.runSaved() })
            },
        )

        setContentView(ScrollView(this).apply { setBackgroundColor(BACKGROUND); addView(column) })
        client.listen(onLink)
        scope.launch { LanDiscovery(this@DevLauncherActivity, client.httpClient).servers().collect(::show) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingLink()?.let(linkField::setText)
    }

    override fun onDestroy() {
        client.stopListening(onLink)
        scope.cancel()
        super.onDestroy()
    }

    /**
     * The link of a scanned QR code, `kotlingo+<application id>://host:port`. Only put in the field: any
     * app can open this screen with a link, so connecting stays the developer's tap.
     */
    private fun incomingLink(): String? =
        intent?.data?.takeIf { it.scheme == "$URL_SCHEME+$packageName" }?.let { "$URL_SCHEME://${it.authority}" }

    private fun connectTyped() {
        val server = ServerAddress.parse(linkField.text.toString())
        if (server == null) linkField.error = "Enter the link kotlingo start printed" else client.use(server)
    }

    private fun showLink(link: DevClient.Link) {
        statusCard.removeAllViews()
        when (link) {
            DevClient.Link.NoServer -> statusCard.addView(
                text(
                    if (client.mode == DevClient.Mode.Saved) "Running the saved version. Pick a dev server to work live again."
                    else "Pick the dev server running kotlingo start for this app. The app then runs its code and updates on every save.",
                    14f,
                    MUTED,
                ),
            )
            is DevClient.Link.Connecting -> {
                statusCard.addView(
                    LinearLayout(this).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        addView(ProgressBar(this@DevLauncherActivity), LinearLayout.LayoutParams(dp(22), dp(22)))
                        addView(text("  Connecting to ${link.server.link}…", 14f, Color.WHITE))
                    },
                )
            }
            is DevClient.Link.Unreachable -> statusCard.addView(
                text("${link.server.link} doesn't answer. The PC may be on another Wi-Fi now, or kotlingo start has stopped. Pick it again below.", 14f, WARNING),
            )
            is DevClient.Link.Refused -> {
                statusCard.addView(text("Not this app's server", 16f, Color.WHITE, bold = true))
                statusCard.addView(text(link.reason, 14f, MUTED))
                statusCard.addView(button("Open it in Kotlin Go instead", PURPLE) { openInKotlinGo(link.server) })
            }
            // Running the server's newest code: the app itself takes over.
            is DevClient.Link.Running -> finish()
        }
    }

    /** Another app's server runs in Kotlin Go, which needs no development build of it. */
    private fun openInKotlinGo(server: ServerAddress) {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(server.link))
        try {
            startActivity(view.setPackage(KOTLIN_GO))
        } catch (e: ActivityNotFoundException) {
            statusCard.addView(text("Kotlin Go isn't installed on this phone. Get it from kotlingo.dev, then open ${server.link}.", 13f, WARNING))
        }
    }

    private fun show(servers: List<FoundServer>) {
        nearby.removeAllViews()
        // Only this app's servers: another app's code would not run on this build's native libraries.
        val mine = servers.filter { it.info.applicationId == null || it.info.applicationId == packageName }
        mine.forEach { found -> nearby.addView(button("${found.info.name}  ·  ${found.server.link}", SURFACE_HIGH) { client.use(found.server) }) }
        nearbyEmpty.visibility = if (mine.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun section(title: String) = text(title.uppercase(), 12f, MUTED, bold = true).apply {
        letterSpacing = 0.1f
        setPadding(0, dp(26), 0, dp(8))
    }

    private fun chip(label: String) = text(label, 11f, PURPLE_LIGHT, bold = true).apply {
        letterSpacing = 0.08f
        background = rounded(Color.argb(60, 0x7F, 0x52, 0xFF), 8)
        setPadding(dp(8), dp(3), dp(8), dp(3))
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(4) }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(SURFACE, 18)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(20) }
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(3), 0, dp(3))
    }

    private fun button(title: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        text = title
        isAllCaps = false
        setTextColor(Color.WHITE)
        textSize = 15f
        stateListAnimator = null
        background = rounded(color, 14)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        setOnClickListener { onClick() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val KOTLIN_GO = "dev.kotlingo.shell"
        val BACKGROUND = Color.rgb(0x0F, 0x0F, 0x11)
        val SURFACE = Color.rgb(0x1B, 0x1B, 0x20)
        val SURFACE_HIGH = Color.rgb(0x2A, 0x2A, 0x31)
        val PURPLE = Color.rgb(0x7F, 0x52, 0xFF)
        val PURPLE_LIGHT = Color.rgb(0xB9, 0xA3, 0xFF)
        val MUTED = Color.rgb(0xA3, 0xA2, 0xAC)
        val WARNING = Color.rgb(0xFF, 0xB4, 0x6B)
    }
}
