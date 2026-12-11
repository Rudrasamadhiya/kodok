package dev.kotlingo.shell

import android.app.Application
import android.content.Context
import android.os.Build
import dev.kotlingo.protocol.ClientMessage
import dev.kotlingo.protocol.PROTOCOL_VERSION
import dev.kotlingo.shell.bundle.PartRepository
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** App-wide objects, created once per process and shared by every open app. */
class KotlinGoApplication : Application() {

    lateinit var httpClient: OkHttpClient
        private set
    lateinit var parts: PartRepository
        private set
    lateinit var hello: ClientMessage.Hello
        private set
    lateinit var servers: ServerHistory
        private set

    /** The crash that ended the previous run, for the home screen to show until dismissed. */
    var lastCrash: String? = null

    /** The same crash, until one dev server connection has sent it to its terminal. */
    val unsentCrash = AtomicReference<String?>(null)

    override fun onCreate() {
        super.onCreate()
        val crashes = CrashStore(filesDir).also { it.install() }
        lastCrash = crashes.take()
        unsentCrash.set(lastCrash)

        httpClient = OkHttpClient.Builder()
            // A ping must be answered before the next one is due. The dev server can stall for a
            // while during a big compile on a busy PC; 30 s keeps that from looking like a lost link.
            .pingInterval(30, TimeUnit.SECONDS)
            .build()
        parts = PartRepository(File(filesDir, "kotlingo/parts"), httpClient)
        servers = ServerHistory(getSharedPreferences("kotlingo", Context.MODE_PRIVATE))
        hello = ClientMessage.Hello(
            protocolVersion = PROTOCOL_VERSION,
            // Written at build time by the kotlinGo<Variant>Runtime task in shell/build.gradle.kts.
            runtimeId = assets.open("kotlingo-runtime-id").bufferedReader().use { it.readText().trim() },
            device = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})",
        )
    }
}
