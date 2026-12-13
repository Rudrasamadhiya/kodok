package dev.kotlingo.shell

import android.os.Handler
import android.os.Looper
import dev.kotlingo.client.ServerAddress
import java.io.File

/** A crash and the dev server whose app threw it: only that server's terminal should see it. */
data class Crash(val server: ServerAddress?, val stackTrace: String)

/**
 * Keeps a crashing app from taking Kotlin Go down with it, as Expo Go's red screen does.
 *
 * An exception on the main thread normally ends the process. Instead the main thread's message loop
 * runs inside a loop of our own, so what an app throws while drawing or handling a tap is handed to
 * [onAppCrash], and the thread goes on. Other threads end as threads do, without ending the process.
 * When no open app takes the crash, Kotlin Go crashes as before and the next start shows it.
 */
class CrashStore(filesDir: File) {
    private val file = File(filesDir, "kotlingo/last-crash.txt")

    /**
     * The open app's crash handler: true when it took the crash and showed it. Null when no app is
     * in front, so the crash is Kotlin Go's own (or an app's in the background) and ends the process.
     */
    @Volatile
    var onAppCrash: ((Throwable) -> Boolean)? = null

    /** The server of the app in front, saved with a crash that ends the process. */
    @Volatile
    var server: ServerAddress? = null

    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            if (thread != Looper.getMainLooper().thread && onAppCrash?.invoke(error) == true) return@setDefaultUncaughtExceptionHandler
            save(error)
            previous?.uncaughtException(thread, error)
        }
        Handler(Looper.getMainLooper()).post {
            while (true) {
                try {
                    Looper.loop()
                } catch (error: Throwable) {
                    if (onAppCrash?.invoke(error) != true) throw error
                }
            }
        }
    }

    /** The crash from the last run, once. */
    fun take(): Crash? = file.takeIf(File::exists)?.let { saved ->
        val text = saved.readText().also { saved.delete() }
        val server = text.substringBefore('\n').removePrefix(SERVER_LINE).takeIf { text.startsWith(SERVER_LINE) }
        Crash(server?.let(ServerAddress::parse), if (server != null) text.substringAfter('\n') else text)
    }

    private fun save(error: Throwable) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(server?.let { "$SERVER_LINE$it\n" }.orEmpty() + error.stackTraceToString())
        }
    }

    private companion object {
        const val SERVER_LINE = "server: "
    }
}
