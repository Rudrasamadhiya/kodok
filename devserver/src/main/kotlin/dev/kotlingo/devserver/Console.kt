package dev.kotlingo.devserver

import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.PrintStream
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Everything the dev server prints goes through here, so the terminal reads as one timeline. */
object Console {
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun info(message: String) = line(" ", message)
    fun success(message: String) = line("+", message)
    fun error(message: String) = line("!", message)

    /**
     * Prints UTF-8 (the QR code's blocks, `·`, `…`) on every system. Java 17 writes the system code
     * page instead, and a Windows console shows UTF-8 only once switched to code page 65001.
     */
    fun useUnicode() {
        System.setOut(PrintStream(FileOutputStream(FileDescriptor.out), true, Charsets.UTF_8))
        System.setErr(PrintStream(FileOutputStream(FileDescriptor.err), true, Charsets.UTF_8))
        if (System.console() == null || !System.getProperty("os.name").startsWith("Windows")) return
        runCatching {
            ProcessBuilder("cmd", "/c", "chcp", "65001").redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor()
        }
    }

    /** Text printed as is, without a timestamp: banners and multi-line details. */
    fun raw(text: String) = synchronized(this) { println(text) }

    private fun line(mark: String, message: String) =
        synchronized(this) { println("${LocalTime.now().format(clock)} $mark $message") }
}
