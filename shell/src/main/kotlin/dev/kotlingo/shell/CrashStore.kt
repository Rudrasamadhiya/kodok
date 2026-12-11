package dev.kotlingo.shell

import java.io.File

/**
 * A loaded app that throws while drawing takes the whole process down: Compose has no way to
 * contain it. This keeps the stack trace so the next start can show it and send it to the PC.
 */
class CrashStore(filesDir: File) {
    private val file = File(filesDir, "kotlingo/last-crash.txt")

    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                file.parentFile?.mkdirs()
                file.writeText(error.stackTraceToString())
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The crash from the last run, once. */
    fun take(): String? = file.takeIf(File::exists)?.let { crash ->
        crash.readText().also { crash.delete() }
    }
}
