package dev.kotlingo.shell.agent

import android.os.Process
import dev.kotlingo.protocol.AgentCommand
import dev.kotlingo.protocol.AgentResult

/**
 * This process's log lines from logcat: println, Log.*, and the exceptions the app logs. An app
 * may read its own logs without any permission.
 */
internal object AppLogs {

    fun read(command: AgentCommand.Logs): AgentResult {
        val args = buildList {
            addAll(listOf("logcat", "-d", "-v", "threadtime", "--pid=${Process.myPid()}"))
            if (command.since != null) addAll(listOf("-T", command.since)) else addAll(listOf("-t", command.lines.toString()))
            if (command.errorsOnly) add("*:W")
        }
        val process = ProcessBuilder(args).redirectErrorStream(true).start()
        val lines = process.inputStream.bufferedReader().readLines()
            .filterNot { it.startsWith("---------") }
            // -T repeats the line at the given time; the caller has seen it already.
            .let { if (command.since != null) it.drop(1) else it }
            .takeLast(command.lines)
        process.waitFor()
        val last = lines.lastOrNull()?.let(::timeOf) ?: command.since
        val text = buildString {
            append(if (lines.isEmpty()) "No new log lines" else lines.joinToString("\n"))
            if (last != null) append("\n\nsince for the next call: ").append(last)
        }
        return AgentResult(text)
    }

    /** `12-13 14:05:01.123` from a threadtime line, the format logcat's -T takes back. */
    private fun timeOf(line: String): String? = line.take(TIME_LENGTH).takeIf { TIME.matches(it) }

    private val TIME = Regex("""\d\d-\d\d \d\d:\d\d:\d\d\.\d\d\d""")
    private const val TIME_LENGTH = 18
}
