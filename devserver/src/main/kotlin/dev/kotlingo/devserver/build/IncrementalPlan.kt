package dev.kotlingo.devserver.build

import dev.kotlingo.protocol.sha256Hex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Decides which Kotlin files a build must compile, from what the last successful build compiled.
 *
 * A file whose declarations stay the same (an edit inside a function body) is compiled alone.
 * When its declarations change, files that mention its top-level names are compiled with it, since
 * their compiled code may call what changed. Deleted files, inline functions changing their
 * declarations, and a different setup (classpath, resource ids, plugins) compile everything: when
 * unsure, compile more. The record is kept on disk, so a restarted dev server starts from it.
 */
class IncrementalPlan(private val stateFile: Path) {

    sealed interface Plan {
        data object UpToDate : Plan
        data class Full(val reason: String) : Plan
        data class Partial(val files: List<Path>) : Plan
    }

    @Serializable
    private data class FileRecord(val hash: String, val signature: String, val names: List<String>)

    @Serializable
    private data class Record(val setup: String, val files: Map<String, FileRecord>)

    private var record: Record? = null
    private var loaded = false

    /** What to compile of [sources] (path → text), given the build [setup] and whether compiled output exists. */
    fun plan(sources: Map<Path, String>, setup: String, outputExists: Boolean): Plan {
        val last = lastRecord() ?: return Plan.Full("first build")
        if (!outputExists) return Plan.Full("no compiled classes kept")
        if (last.setup != setup) return Plan.Full("libraries, plugins or resource ids changed")
        val removed = last.files.keys - sources.keys.map(Path::toString).toSet()
        if (removed.isNotEmpty()) return Plan.Full("${removed.size} files deleted")

        val changed = sources.filter { (path, text) -> last.files[path.toString()]?.hash != sha256Hex(text.toByteArray()) }
        if (changed.isEmpty()) return Plan.UpToDate

        val reshaped = changed.filter { (path, text) ->
            val previous = last.files[path.toString()] ?: return@filter true
            previous.signature != signature(text)
        }
        if (reshaped.any { (_, text) -> INLINE.containsMatchIn(text) }) return Plan.Full("an inline function's file changed shape")

        val names = reshaped.flatMap { (path, text) -> topLevelNames(text) + last.files[path.toString()]?.names.orEmpty() }.toSet()
        val users = if (names.isEmpty()) emptyMap() else {
            val pattern = Regex("""\b(${names.joinToString("|") { Regex.escape(it) }})\b""")
            sources.filter { (path, text) -> path !in changed && pattern.containsMatchIn(text) }
        }
        val files = (changed.keys + users.keys).sorted()
        return if (files.size * 2 > sources.size) Plan.Full("${files.size} of ${sources.size} files affected") else Plan.Partial(files)
    }

    /** Records [sources] as compiled by a successful build with [setup]. */
    fun commit(sources: Map<Path, String>, setup: String) {
        val files = sources.entries.associate { (path, text) ->
            path.toString() to FileRecord(sha256Hex(text.toByteArray()), signature(text), topLevelNames(text))
        }
        record = Record(setup, files).also { stateFile.writeText(json.encodeToString(Record.serializer(), it)) }
    }

    private fun lastRecord(): Record? {
        if (!loaded) {
            loaded = true
            record = runCatching { json.decodeFromString(Record.serializer(), stateFile.readText()) }.getOrNull()
                .takeIf { stateFile.exists() }
        }
        return record
    }

    internal companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val INLINE = Regex("""\binline\s+(fun|val)\b""")
        private const val MODIFIERS =
            """(?:(?:public|private|internal|protected|override|open|abstract|sealed|data|enum|inline|suspend|const|lateinit|operator|infix|tailrec|external|annotation|value|inner|expect|actual)\s+)*"""
        private val DECLARATION = Regex("""^${MODIFIERS}(?:fun|class|interface|object|val|var|typealias|constructor)\b""")
        private val TOP_LEVEL_NAME = Regex("""^${MODIFIERS}(?:fun|class|interface|object|val|var|typealias)\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)""")

        /**
         * The file's declarations at the top level and one level in (class members), with their full
         * parameter lists and annotations: what other files compile against. Function bodies are left out.
         */
        fun signature(text: String): String = buildString {
            var openParens = 0
            text.lineSequence().forEach { line ->
                val indent = line.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 4L else 1L }
                val code = line.trim()
                val starts = indent <= 4 && (code.startsWith("@") || DECLARATION.containsMatchIn(code))
                if (starts || openParens > 0) {
                    appendLine(code)
                    openParens = (openParens + code.count { it == '(' } - code.count { it == ')' }).coerceAtLeast(0)
                }
            }
        }

        /** Names declared at the top level of the file: what other files can refer to. */
        fun topLevelNames(text: String): List<String> =
            text.lineSequence().filter { it.isNotEmpty() && !it[0].isWhitespace() }
                .mapNotNull { TOP_LEVEL_NAME.find(it.trim())?.groupValues?.get(1) }
                .distinct().toList()
    }
}
