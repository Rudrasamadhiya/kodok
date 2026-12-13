package dev.kotlingo.devclient

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.text.format.DateUtils
import android.widget.TextView
import android.widget.Toast
import dev.kotlingo.client.ConnectionEvent
import dev.kotlingo.client.DevServerConnection
import dev.kotlingo.client.PartRepository
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.client.ShakeDetector
import dev.kotlingo.protocol.AgentResult
import dev.kotlingo.protocol.ClientMessage
import dev.kotlingo.protocol.DEV_CLIENT_RUNTIME_PREFIX
import dev.kotlingo.protocol.PROTOCOL_VERSION
import dev.kotlingo.protocol.PartKind
import dev.kotlingo.protocol.ServerMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit

/**
 * Kotlin Go inside a development build, the way Expo's development builds work: the app opens on its
 * launcher until it is connected to `kotlingo start` for this app, runs the newest code from there and
 * starts again on every save. Or, picked in the launcher, it runs the version the developer saved, with
 * no PC. The tools pill and a shake open its menu.
 */
internal class DevClient(
    private val app: Application,
    /** The build whose code runs now; null when the code installed with the APK runs. */
    private val runningBuild: String?,
    /** Set after a restart onto new code: the launcher is not shown again for it. */
    private val freshStart: Boolean,
) {

    /** How the app runs: from the dev server, or the saved version without one. */
    enum class Mode { Connected, Saved }

    /** Where the connection stands, as the launcher shows it. */
    sealed interface Link {
        data object NoServer : Link
        data class Connecting(val server: ServerAddress) : Link
        data class Unreachable(val server: ServerAddress) : Link
        data class Refused(val server: ServerAddress, val reason: String) : Link
        /** Connected and running the server's newest code. */
        data class Running(val server: ServerAddress) : Link
    }

    private val preferences = app.getSharedPreferences("kotlingo-devclient", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val code = CodePatch(app)
    val httpClient: OkHttpClient = OkHttpClient.Builder().pingInterval(30, TimeUnit.SECONDS).build()
    private val parts = PartRepository(File(app.cacheDir, "kotlingo-devclient/parts"), httpClient)
    private var connection: Job? = null
    private var shownActivity = WeakReference<Activity>(null)
    private val shake = ShakeDetector(app) { shownActivity.get()?.let(::showMenu) }
    private var send: ((ClientMessage) -> Unit)? = null

    /** Whether the launcher was shown in this process: closing it leaves the app as it is. */
    private var launcherShown = false

    val mode: Mode get() = if (preferences.getString(MODE, null) == Mode.Saved.name) Mode.Saved else Mode.Connected

    var link: Link = Link.NoServer
        private set(value) {
            field = value
            listeners.forEach { it(value) }
        }

    private val listeners = mutableListOf<(Link) -> Unit>()

    /** Calls [listener] with the link now and on every change, until [stopListening]. */
    fun listen(listener: (Link) -> Unit) {
        listeners += listener
        listener(link)
    }

    fun stopListening(listener: (Link) -> Unit) {
        listeners -= listener
    }

    /** The dev server this build runs from: the one picked in the launcher, else the one that built it. */
    val server: ServerAddress? get() = (preferences.getString(SERVER, null) ?: builtBy)?.let(ServerAddress::parse)

    /** The dev server that made this APK when the phone asked it to; null for `kotlingo build development`. */
    private val builtBy: String? by lazy {
        app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
            .metaData?.getString(BUILT_BY)?.takeIf { it.isNotEmpty() }
    }

    /** When the saved version was saved; null when there is none, and the APK's own code is the saved version. */
    val savedAt: Long? get() = code.madeAt(CodePatch.Copy.Saved)

    fun start() {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                shownActivity = WeakReference(activity)
                shake.start()
                if (activity is DevLauncherActivity || activity is RestartActivity) return
                ToolsPill.attach(activity, onReload = ::reload, onMenu = { showMenu(activity) })
                // Like Expo: until it runs the server's code, the app opens on the launcher.
                if (mode == Mode.Connected && link !is Link.Running && !freshStart && !launcherShown) openLauncher(activity)
            }

            override fun onActivityPaused(activity: Activity) = shake.stop()
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        if (mode == Mode.Connected) server?.let(::connect)
    }

    private fun openLauncher(activity: Activity) {
        launcherShown = true
        activity.startActivity(Intent(activity, DevLauncherActivity::class.java))
    }

    /** Runs the app from [server] from now on. */
    fun use(server: ServerAddress) {
        // Saved at once: a restart may end this process.
        preferences.edit().putString(SERVER, server.toString()).putString(MODE, Mode.Connected.name).commit()
        connect(server)
    }

    /** Runs the saved version from now on, without the PC, starting again on it. */
    fun runSaved() {
        connection?.cancel()
        preferences.edit().putString(MODE, Mode.Saved.name).commit()
        restart()
    }

    /** Keeps the code running now as the version the app runs without the PC. */
    fun saveVersion() {
        toast(if (code.keepNewest()) "Saved: this version now runs without the PC too" else "Nothing to save yet: connect to the dev server first")
    }

    private fun connect(server: ServerAddress) {
        connection?.cancel()
        val hello = ClientMessage.Hello(
            protocolVersion = PROTOCOL_VERSION,
            runtimeId = DEV_CLIENT_RUNTIME_PREFIX + app.packageName,
            device = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, development build)",
        )
        link = Link.Connecting(server)
        connection = scope.launch {
            // An address that no longer answers (another Wi-Fi, the PC's address changed): the launcher says so.
            launch {
                delay(UNREACHABLE_AFTER)
                if (link is Link.Connecting) {
                    link = Link.Unreachable(server)
                    if (!launcherShown) shownActivity.get()?.takeUnless { it is DevLauncherActivity }?.let(::openLauncher)
                }
            }
            DevServerConnection(httpClient, server, hello).events().collect { event ->
                when (event) {
                    is ConnectionEvent.Opened -> send = event.send
                    is ConnectionEvent.Lost -> send = null
                    is ConnectionEvent.Received -> handle(server, event.message)
                }
            }
        }
    }

    private suspend fun handle(server: ServerAddress, message: ServerMessage) {
        when (message) {
            is ServerMessage.BundleReady -> if (message.id == runningBuild) link = Link.Running(server) else {
                try {
                    val dex = message.parts.filter { it.kind == PartKind.Dex }.map { parts.get(server, it) }
                    code.save(message.id, dex)
                    preferences.edit().putBoolean(FRESH, true).commit()
                    restart()
                } catch (e: IOException) {
                    toast("Could not download the new build: ${e.message}")
                }
            }
            is ServerMessage.BuildFailed -> toast("Build failed: ${message.diagnostics.firstOrNull() ?: "see the terminal"}")
            is ServerMessage.Rejected -> {
                link = Link.Refused(server, message.reason)
                connection?.cancel()
                if (!launcherShown) shownActivity.get()?.takeUnless { it is DevLauncherActivity }?.let(::openLauncher)
            }
            ServerMessage.SaveVersion -> saveVersion()
            is ServerMessage.AgentRequest -> send?.invoke(
                ClientMessage.AgentReply(message.id, AgentResult("The MCP tools work in the Kotlin Go app; development builds do not answer them yet.", failed = true)),
            )
            ServerMessage.Building, is ServerMessage.Welcome -> Unit
        }
    }

    private fun reload() = if (mode == Mode.Connected) restart() else toast("Running the saved version: connect to a dev server for new code")

    private fun showMenu(activity: Activity) {
        val connected = mode == Mode.Connected
        val actions = buildList<Pair<String, () -> Unit>> {
            add("Reload" to ::reload)
            if (connected) add("Save this version (runs without the PC)" to ::saveVersion)
            if (connected) add("Run the saved version" to ::runSaved)
            add((if (connected) "Change dev server" else "Connect to a dev server") to { openLauncher(activity) })
        }
        AlertDialog.Builder(activity)
            .setTitle(activity.applicationInfo.loadLabel(activity.packageManager))
            .setView(
                TextView(activity).apply {
                    text = about()
                    textSize = 13f
                    val pad = (20 * resources.displayMetrics.density).toInt()
                    setPadding(pad, pad / 2, pad, 0)
                },
            )
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton("Close", null)
            .show()
    }

    /** The build, as the menu tells it: how it runs, its version, and the Android versions it runs on. */
    private fun about(): String {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        @Suppress("DEPRECATION")
        val versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val minSdk = if (Build.VERSION.SDK_INT >= 24) app.applicationInfo.minSdkVersion else null
        val now = when (val current = link) {
            is Link.Running -> "Connected to ${current.server.link}, live"
            is Link.Connecting -> "Connecting to ${current.server.link}…"
            is Link.Unreachable -> "${current.server.link} doesn't answer"
            is Link.Refused -> "Refused by ${current.server.link}"
            Link.NoServer -> if (mode == Mode.Saved) "Running the saved version, without the PC" else "No dev server picked"
        }
        val saved = savedAt?.let { "Saved version: ${DateUtils.getRelativeTimeSpanString(it)}" } ?: "Saved version: the APK's own code"
        return listOfNotNull(
            now,
            "Development build · ${info.versionName ?: "no version name"} ($versionCode)",
            minSdk?.let { "Runs on Android ${androidVersion(it)} and newer · targets Android ${androidVersion(app.applicationInfo.targetSdkVersion)}" },
            saved,
        ).joinToString("\n")
    }

    /** Starts the app again in a new process, which loads its code first. */
    fun restart() {
        val intent = Intent(app, RestartActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(RestartActivity.EXTRA_PID, Process.myPid())
        app.startActivity(intent)
    }

    private fun toast(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()

    companion object {
        private const val SERVER = "server"
        private const val MODE = "mode"
        private const val FRESH = "fresh"
        private const val UNREACHABLE_AFTER = 8_000L
        private const val BUILT_BY = "dev.kotlingo.devclient.DEV_SERVER"

        /** Set by [DevClientProvider] when the app's process starts. */
        lateinit var instance: DevClient
            internal set

        internal fun start(app: Application) {
            val preferences = app.getSharedPreferences("kotlingo-devclient", Context.MODE_PRIVATE)
            val copy = if (preferences.getString(MODE, null) == Mode.Saved.name) CodePatch.Copy.Saved else CodePatch.Copy.Newest
            val fresh = preferences.getBoolean(FRESH, false)
            if (fresh) preferences.edit().remove(FRESH).apply()
            val running = try {
                CodePatch(app).load(copy)
            } catch (e: ReflectiveOperationException) {
                Toast.makeText(app, "Kotlin Go could not load the saved build on this Android version", Toast.LENGTH_LONG).show()
                null
            }
            if (running != null) dropIfItCrashesAtStart(app, copy)
            instance = DevClient(app, running, fresh).also { it.start() }
        }

        /**
         * A build that crashes while the app starts would crash it before it can reach the dev server
         * for a fixed one, so such a build is dropped: the next start runs the installed code.
         */
        private fun dropIfItCrashesAtStart(app: Application, copy: CodePatch.Copy) {
            val startedAt = SystemClock.uptimeMillis()
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                if (SystemClock.uptimeMillis() - startedAt < START_CRASH_WINDOW_MS) CodePatch(app).clear(copy)
                previous?.uncaughtException(thread, error)
            }
        }

        private const val START_CRASH_WINDOW_MS = 10_000L

        /** Android's version for API [level], as people know it: 24 is 7.0. */
        private fun androidVersion(level: Int): String = when (level) {
            21 -> "5.0"; 22 -> "5.1"; 23 -> "6"; 24 -> "7.0"; 25 -> "7.1"; 26 -> "8.0"; 27 -> "8.1"; 28 -> "9"
            in 29..36 -> (level - 19).toString()
            else -> "API $level"
        }
    }
}
