package dev.kotlingo.devserver

import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Everything the dev server prints goes through here, so the terminal reads as one timeline. */
object Console {
    private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun info(message: String) = line(" ", message)
    fun success(message: String) = line("+", message)
    fun error(message: String) = line("!", message)

    /** Text printed as is, without a timestamp: banners and multi-line details. */
    fun raw(text: String) = synchronized(this) { println(text) }

    private fun line(mark: String, message: String) =
        synchronized(this) { println("${LocalTime.now().format(clock)} $mark $message") }
}
