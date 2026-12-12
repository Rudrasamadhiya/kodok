package dev.kotlingo.devserver.build

import dev.kotlingo.protocol.Diagnostic

/**
 * A failed build for the terminal: errors grouped by cause, a one-line fix hint per cause, and only
 * the first few errors, since one mistake often causes dozens. The full list goes to a log file.
 */
internal class ErrorReport(private val errors: List<Diagnostic>) {

    class Cause(val name: String, val hint: String?, val errors: List<Diagnostic>)

    /** Causes in the order their first error appeared. */
    val causes: List<Cause> = errors.groupBy(::causeOf).map { (name, errors) -> Cause(name, hintFor(name), errors) }

    fun summary(): String {
        val files = errors.mapNotNull { it.file }.distinct().size
        val count = if (errors.size == 1) "1 error" else "${errors.size} errors"
        return if (files > 0) "$count in ${if (files == 1) "1 file" else "$files files"}" else count
    }

    /** The first [limit] errors, under their causes. */
    fun details(limit: Int = SHOWN): String = buildString {
        var left = limit
        for (cause in causes) {
            if (left == 0) break
            if (cause.errors.size == 1) {
                // A single error is its own heading.
                append("    ").appendLine(cause.errors.single())
                if (cause.hint != null) append("      → ").appendLine(cause.hint)
                left--
                continue
            }
            append("    ").append(cause.name).append(" (").append(cause.errors.size).appendLine(')')
            if (cause.hint != null) append("      → ").appendLine(cause.hint)
            cause.errors.take(left).forEach { append("      ").appendLine(it) }
            left -= minOf(left, cause.errors.size)
        }
        val hidden = errors.size - limit
        if (hidden > 0) append("    …and ").append(hidden).append(" more")
    }.trimEnd()

    /** Every error, for the log file. */
    fun full(): String = errors.joinToString("\n", postfix = "\n")

    companion object {
        const val SHOWN = 5

        /** The kind of error: the message without the names and numbers that differ between instances. */
        internal fun causeOf(error: Diagnostic): String {
            val message = error.message.lineSequence().first().removePrefix("error: ")
            return message
                .replace(QUOTED, "")
                .replace(Regex("""\d+"""), "N")
                .substringBefore(": ")
                .replace(Regex("""\s+"""), " ")
                .trimEnd('.', ' ')
                .take(80)
        }

        private val QUOTED = Regex("""'[^']*'|`[^`]*`|"[^"]*"""")

        private val HINTS = listOf(
            "Unresolved reference" to "Check the spelling and imports. A new library needs a restart of kotlingo start.",
            "@Composable invocations can only happen" to "Call composables only from other @Composable functions.",
            "Type mismatch" to "The value's type differs from what the code expects there; convert it or change the declaration.",
            "Argument type mismatch" to "The value's type differs from what the code expects there; convert it or change the declaration.",
            "No value passed for parameter" to "Pass the missing argument, or give the parameter a default value.",
            "None of the following candidates is applicable" to "The arguments match no overload; check their names, order and types.",
            "Syntax error" to "Check brackets, quotes and commas just before this line.",
            "Expecting" to "Check brackets, quotes and commas just before this line.",
            "Unexpected tokens" to "Check brackets, quotes and commas just before this line.",
            "Conflicting declarations" to "Two declarations share a name in one scope; rename or remove one.",
            "Overload resolution ambiguity" to "Several functions fit; add an explicit type or a named argument.",
            "resource" to "A resource is missing or misnamed: check the name under res/ (lowercase, a-z, 0-9 and _ only).",
            "failed linking" to "A resource file is broken or refers to one that does not exist; see the error above it.",
            "unbound prefix" to "An XML attribute uses a namespace prefix (like app:) its file does not declare.",
        )

        /** Capitalised keys start a compiler message; lowercase ones are words anywhere in a tool's message. */
        internal fun hintFor(cause: String): String? =
            HINTS.firstOrNull { (key, _) ->
                if (key.first().isLowerCase()) cause.contains(key, ignoreCase = true) else cause.startsWith(key)
            }?.second
    }
}
