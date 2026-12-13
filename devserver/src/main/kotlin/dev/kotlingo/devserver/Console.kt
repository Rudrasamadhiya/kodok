package dev.kotlingo.devserver

import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.PrintStream
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.TimeSource

/** Everything the dev server prints goes through here, so the terminal reads as one timeline. */
object Console {
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun info(message: String) = line(" ", message)
    fun success(message: String) = line("+", message)
    fun error(message: String) = line("!", message)

    /** False on a console that cannot show UTF-8: output then uses plain ASCII instead of `·`, `…` and blocks. */
    var unicode = true
        private set

    /**
     * Prints UTF-8 (the QR code's blocks, `·`, `…`) on every system. Java 17 writes the system code
     * page instead, and a Windows console shows UTF-8 only once switched to code page 65001 (the start
     * script does that, and sets KOTLINGO_ASCII when it cannot).
     */
    fun useUnicode() {
        System.setOut(PrintStream(FileOutputStream(FileDescriptor.out), true, Charsets.UTF_8))
        System.setErr(PrintStream(FileOutputStream(FileDescriptor.err), true, Charsets.UTF_8))
        if (System.getenv("KOTLINGO_ASCII") == "1") {
            unicode = false
            return
        }
        if (System.console() == null || !System.getProperty("os.name").startsWith("Windows")) return
        unicode = runCatching {
            ProcessBuilder("cmd", "/c", "chcp", "65001").redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0
        }.getOrDefault(false)
    }

    /** Text printed as is, without a timestamp: banners and multi-line details. */
    fun raw(text: String) = print(text)

    /**
     * One status line that updates in place, like "Downloading… 40%"; null removes it. Other output
     * prints above it. Shown only in a terminal: logs and pipes get the lines that follow instead.
     */
    fun progress(message: String?) {
        if (System.console() == null) return
        synchronized(this) {
            if (live == null && message != null) liveSince = TimeSource.Monotonic.markNow()
            live = message
            draw()
            if (message != null && ticker == null) ticker = thread(isDaemon = true, name = "progress") { tick() }
        }
    }

    private var live: String? = null
    private var liveSince = TimeSource.Monotonic.markNow()
    private var liveLength = 0
    private var frame = 0
    private var ticker: Thread? = null

    /** Turns the spinner while a status line shows, so a long wait visibly is not a hang. */
    private fun tick() {
        while (true) {
            Thread.sleep(SPIN_INTERVAL)
            synchronized(this) {
                if (live == null) {
                    ticker = null
                    return
                }
                frame++
                draw()
            }
        }
    }

    /** Redraws the status line in place: "⠹ Reading the project with Gradle… 12 s". */
    private fun draw() {
        val message = live
        val text = if (message == null) "" else {
            val spinner = if (unicode) SPINNER else ASCII_SPINNER
            val seconds = liveSince.elapsedNow().inWholeSeconds
            plain("${spinner[frame % spinner.length]} $message" + if (seconds > 0) "  $seconds s" else "")
        }
        // A carriage return and spaces, not escape codes: old Windows consoles show those as text.
        kotlin.io.print("\r" + text.padEnd(liveLength) + if (message == null) "\r" else "")
        System.out.flush()
        liveLength = text.length
    }

    private fun line(mark: String, message: String) = print("${LocalTime.now().format(clock)} $mark $message")

    /** Prints above the status line: clears it, prints, and draws it again below. */
    private fun print(text: String) = synchronized(this) {
        val pending = live
        if (pending != null) {
            live = null
            draw()
        }
        println(plain(text))
        if (pending != null) {
            live = pending
            draw()
        }
    }

    private const val SPINNER = "⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏"
    private const val ASCII_SPINNER = "|/-\\"
    private const val SPIN_INTERVAL = 100L

    private fun plain(text: String): String =
        if (unicode) text else ASCII.entries.fold(text) { result, (from, to) -> result.replace(from, to) }

    private val ASCII = mapOf("·" to "-", "…" to "...", "→" to "->", "—" to "-", "‘" to "'", "’" to "'", "“" to "\"", "”" to "\"", "▰" to "#", "▱" to "-", "✓" to "ok", "✗" to "X")
}

/** A duration the way the terminal shows it: "40 ms", "7.2 s". */
internal fun shortTime(duration: Duration): String =
    if (duration.inWholeMilliseconds < 1000) "${duration.inWholeMilliseconds} ms"
    else String.format(Locale.ROOT, "%.1f s", duration.inWholeMilliseconds / 1000.0)
