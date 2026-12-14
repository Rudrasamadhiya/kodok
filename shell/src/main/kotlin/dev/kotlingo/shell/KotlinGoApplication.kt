package dev.kotlingo.shell

import android.app.Application
import android.content.Context
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import dev.kotlingo.client.PartRepository
import dev.kotlingo.protocol.ClientMessage
import dev.kotlingo.protocol.PROTOCOL_VERSION
import dev.kotlingo.shell.home.LauncherIcons
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** App-wide objects, created once per process and shared by every open app. */
class KotlinGoApplication : Application() {

    lateinit var httpClient: OkHttpClient
        private set
    lateinit var parts: PartRepository
        private set
    lateinit var hello: ClientMessage.Hello
        private set
    lateinit var projects: ProjectHistory
        private set
    lateinit var settings: ShellSettings
        private set
    lateinit var launcherIcons: LauncherIcons
        private set

    /**
     * On Android 8.1 to 10: the shell's and the app in front's resources together. Libraries keep the
     * application context (Media3, image loaders, WorkManager) and read resources and assets through it.
     */
    var combinedResources: Resources? = null

    override fun getResources(): Resources = combinedResources ?: super.getResources()

    override fun getAssets(): AssetManager = combinedResources?.assets ?: super.getAssets()

    /** Catches what an open app throws, so Kotlin Go shows it in place of closing. */
    lateinit var crashes: CrashStore
        private set

    /** The crash that ended the previous run, for the home screen to show until dismissed. */
    var lastCrash: String? = null

    /** The same crash, until its own dev server's connection has sent it to its terminal. */
    val unsentCrash = AtomicReference<Crash?>(null)

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        launcherIcons.update()
    }

    override fun onCreate() {
        super.onCreate()
        crashes = CrashStore(filesDir).also { it.install() }
        val crash = crashes.take()
        lastCrash = crash?.stackTrace
        unsentCrash.set(crash)

        httpClient = OkHttpClient.Builder()
            // A ping must be answered before the next one is due. The dev server can stall for a
            // while during a big compile on a busy PC; 30 s keeps that from looking like a lost link.
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
        parts = PartRepository(File(filesDir, "kotlingo/parts"), httpClient)
        val preferences = getSharedPreferences("kotlingo", Context.MODE_PRIVATE)
        projects = ProjectHistory(preferences)
        settings = ShellSettings(preferences)
        launcherIcons = LauncherIcons(this, settings.settings)
        if (lastCrash != null) launcherIcons.showCrashed()
        // The icon's tile follows a theme chosen in Profile; onConfigurationChanged follows the system's.
        MainScope().launch { settings.settings.collect { launcherIcons.update() } }
        hello = ClientMessage.Hello(
            protocolVersion = PROTOCOL_VERSION,
            // Written at build time by the kotlinGo<Variant>Runtime task in shell/build.gradle.kts.
            runtimeId = assets.open("kotlingo-runtime-id").bufferedReader().use { it.readText().trim() },
            device = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})",
        )
    }
}
