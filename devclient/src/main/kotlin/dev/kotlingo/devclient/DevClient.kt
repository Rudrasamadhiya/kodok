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
 * Kotlin Go inside a development build: keeps the app connected to `kotlingo start --dev-client`
 * and starts it again on the newest code after every save. Shake for the developer menu.
 */
internal class DevClient(private val app: Application, private val runningBuild: String?) {

    private val preferences = app.getSharedPreferences("kotlingo-devclient", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val code = CodePatch(app)
    val httpClient: OkHttpClient = OkHttpClient.Builder().pingInterval(30, TimeUnit.SECONDS).build()
    private val parts = PartRepository(File(app.cacheDir, "kotlingo-devclient/parts"), httpClient)
    private var connection: Job? = null
    private var shownActivity = WeakReference<Activity>(null)
    private val shake = ShakeDetector(app) { shownActivity.get()?.let(::showMenu) }

    /** The dev server this build runs from: the one picked in the launcher, else the one that built it. */
    val server: ServerAddress? get() = (preferences.getString(SERVER, null) ?: builtBy)?.let(ServerAddress::parse)

    /** The dev server that made this APK when the phone asked it to; null for `kotlingo build development`. */
    private val builtBy: String? by lazy {
        app.packageManager.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
            .metaData?.getString(BUILT_BY)?.takeIf { it.isNotEmpty() }
    }

    fun start() {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                shownActivity = WeakReference(activity)
                shake.start()
                if (activity is DevLauncherActivity || activity is RestartActivity) return
                if (server == null) activity.startActivity(Intent(activity, DevLauncherActivity::class.java))
                else ToolsPill.attach(activity, onReload = ::restart, onMenu = { showMenu(activity) })
            }

            override fun onActivityPaused(activity: Activity) = shake.stop()
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        server?.let(::connect)
    }

    /** Runs the app from [server] from now on. */
    fun use(server: ServerAddress) {
        // Saved at once: the restart that follows ends this process.
        preferences.edit().putString(SERVER, server.toString()).commit()
        connect(server)
    }

    private fun connect(server: ServerAddress) {
        connection?.cancel()
        val hello = ClientMessage.Hello(
            protocolVersion = PROTOCOL_VERSION,
            runtimeId = DEV_CLIENT_RUNTIME_PREFIX + app.packageName,
            device = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, development build)",
        )
        reached = false
        connection = scope.launch {
            // An address that no longer answers (another Wi-Fi, the PC's address changed): pick the server again.
            launch {
                delay(UNREACHABLE_AFTER)
                if (!reached) shownActivity.get()?.let { activity ->
                    activity.startActivity(
                        Intent(activity, DevLauncherActivity::class.java).putExtra(DevLauncherActivity.EXTRA_UNREACHABLE, server.link),
                    )
                }
            }
            DevServerConnection(httpClient, server, hello).events().collect { event ->
                when (event) {
                    is ConnectionEvent.Opened -> {
                        reached = true
                        send = event.send
                    }
                    is ConnectionEvent.Lost -> send = null
                    is ConnectionEvent.Received -> handle(server, event.message)
                }
            }
        }
    }

    private var send: ((ClientMessage) -> Unit)? = null

    /** Whether the dev server has answered since this build last connected to one. */
    private var reached = false

    private suspend fun handle(server: ServerAddress, message: ServerMessage) {
        when (message) {
            is ServerMessage.BundleReady -> if (message.id != runningBuild) {
                try {
                    val dex = message.parts.filter { it.kind == PartKind.Dex }.map { parts.get(server, it) }
                    code.save(message.id, dex)
                    restart()
                } catch (e: IOException) {
                    toast("Could not download the new build: ${e.message}")
                }
            }
            is ServerMessage.BuildFailed -> toast("Build failed: ${message.diagnostics.firstOrNull() ?: "see the terminal"}")
            is ServerMessage.Rejected -> {
                toast(message.reason)
                connection?.cancel()
            }
            is ServerMessage.AgentRequest -> send?.invoke(
                ClientMessage.AgentReply(message.id, AgentResult("The MCP tools work in the Kotlin Go app; development builds do not answer them yet.", failed = true)),
            )
            ServerMessage.Building, is ServerMessage.Welcome -> Unit
        }
    }

    private fun showMenu(activity: Activity) {
        val actions = listOf<Pair<String, () -> Unit>>(
            "Reload" to ::restart,
            "Change dev server" to {
                preferences.edit().remove(SERVER).apply()
                activity.startActivity(Intent(activity, DevLauncherActivity::class.java))
            },
            "Run the installed code" to {
                code.clear()
                restart()
            },
        )
        val where = server?.link ?: "no dev server"
        AlertDialog.Builder(activity)
            .setTitle(if (send != null) "Connected to $where" else "Not connected · $where")
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton("Close", null)
            .show()
    }

    /** Starts the app again in a new process, which loads the newest saved code first. */
    fun restart() {
        val intent = Intent(app, RestartActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(RestartActivity.EXTRA_PID, Process.myPid())
        app.startActivity(intent)
    }

    private fun toast(text: String) = Toast.makeText(app, text, Toast.LENGTH_LONG).show()

    companion object {
        private const val SERVER = "server"
        private const val UNREACHABLE_AFTER = 8_000L
        private const val BUILT_BY = "dev.kotlingo.devclient.DEV_SERVER"

        /** Set by [DevClientProvider] when the app's process starts. */
        lateinit var instance: DevClient
            internal set

        internal fun start(app: Application) {
            val running = try {
                CodePatch(app).load()
            } catch (e: ReflectiveOperationException) {
                Toast.makeText(app, "Kotlin Go could not load the saved build on this Android version", Toast.LENGTH_LONG).show()
                null
            }
            if (running != null) dropIfItCrashesAtStart(app)
            instance = DevClient(app, running).also { it.start() }
        }

        /**
         * A saved build that crashes while the app starts would crash it before it can reach the dev
         * server for a fixed one, so such a build is dropped: the next start runs the installed code.
         */
        private fun dropIfItCrashesAtStart(app: Application) {
            val startedAt = SystemClock.uptimeMillis()
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                if (SystemClock.uptimeMillis() - startedAt < START_CRASH_WINDOW_MS) CodePatch(app).clear()
                previous?.uncaughtException(thread, error)
            }
        }

        private const val START_CRASH_WINDOW_MS = 10_000L
    }
}
