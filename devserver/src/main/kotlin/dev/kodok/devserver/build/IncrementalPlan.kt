package dev.kodok.devserver.build

import dev.kodok.protocol.sha256Hex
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
        val files = withCounterparts(changed.keys + users.keys, sources).sorted()
        return if (files.size * 2 > sources.size) Plan.Full("${files.size} of ${sources.size} files affected") else Plan.Partial(files)
    }

    /**
     * [files], with the other half of every multiplatform declaration in them: the compiler takes an
     * `expect` and its `actual` only together.
     */
    private fun withCounterparts(files: Set<Path>, sources: Map<Path, String>): Set<Path> {
        val halves = sources.filterValues(EXPECT_ACTUAL::containsMatchIn).mapValues { (_, text) -> topLevelNames(text).toSet() }
        val all = files.toMutableSet()
        do {
            val names = halves.filterKeys(all::contains).values.flatten().toSet()
            val grew = all.addAll(halves.filterValues { it.any(names::contains) }.keys)
        } while (grew)
        return all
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
        private val EXPECT_ACTUAL = Regex("""^(?:\w+\s+)*(?:expect|actual)\s""", RegexOption.MULTILINE)
        private const val MODIFIERS =
            """(?:(?:public|private|internal|protected|override|open|abstract|sealed|data|enum|inline|suspend|const|lateinit|operator|infix|tailrec|external|annotation|value|inner|expect|actual)\s+)*"""
        private val DECLARATION = Regex("""^${MODIFIERS}(?:fun|class|interface|object|val|var|typealias|constructor)\b""")
        private val TOP_LEVEL_NAME = Regex("""^${MODIFIERS}(?:fun|class|interface|object|val|var|typealias)\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)""")

        private val PRIVATE = Regex("""^(?:(?:internal|protected|override|open|abstract|sealed|data|enum|inline|suspend|lateinit|operator|infix|tailrec|external|annotation|value|inner|expect|actual)\s+)*private\s""")
        private val PROPERTY = Regex("""^${MODIFIERS}(?:val|var)\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?\w+\s*(:)?""")
        private val CONST = Regex("""\bconst\s""")
        /** A constructor call: the property's type is the class named. */
        private val CONSTRUCTOR = Regex("""^((?:[a-z]\w*\.)*[A-Z]\w*)\s*\(""")
        private val LITERALS = listOf(
            Regex("""^"(?:[^"\\$]|\\.)*"$""") to "String",
            Regex("""^(?:true|false)$""") to "Boolean",
            Regex("""^-?\d{1,9}$""") to "Int",
            Regex("""^-?\d[\d_]*L$""") to "Long",
            Regex("""^-?\d+\.\d+$""") to "Double",
            Regex("""^-?\d+(?:\.\d+)?[fF]$""") to "Float",
        )

        /**
         * The file's declarations at the top level and one level in (class members), with their full
         * parameter lists and annotations: what other files compile against. Function bodies are left out,
         * and so is what other files can't see or don't compile against: private declarations, and the
         * value of a property whose type does not depend on it (`val Primary = Color(0xFF6650A4)`, a theme
         * color). A value whose type could change with it (`val pages = listOf(…)`) stays in.
         */
        fun signature(text: String): String = buildString {
            var openParens = 0
            // Inside a declaration left out, or a property's value: its lines go on until its parentheses close.
            var skipping = false
            text.lineSequence().forEach { line ->
                val indent = line.takeWhile { it == ' ' || it == '\t' }.sumOf { if (it == '\t') 4L else 1L }
                val code = line.trim()
                if (openParens > 0) {
                    if (!skipping) appendLine(code)
                    openParens = (openParens + code.count { it == '(' } - code.count { it == ')' }).coerceAtLeast(0)
                    return@forEach
                }
                if (indent > 4 || !(code.startsWith("@") || DECLARATION.containsMatchIn(code))) return@forEach
                val kept = if (PRIVATE.containsMatchIn(code)) null else propertyShape(code) ?: code
                kept?.let(::appendLine)
                skipping = kept != code
                openParens = (code.count { it == '(' } - code.count { it == ')' }).coerceAtLeast(0)
            }
        }

        /** What other files compile against of a property declared on [code]; null when that is the whole line. */
        internal fun propertyShape(code: String): String? {
            val declaration = PROPERTY.find(code) ?: return null
            val equals = assignment(code).takeIf { it >= declaration.range.last } ?: return null
            val declared = code.substring(0, equals).trimEnd()
            if (CONST.containsMatchIn(declared)) return null
            // A type written out is all callers see.
            if (declaration.groupValues[1].isNotEmpty()) return declared
            val value = code.substring(equals + 1).trim()
            CONSTRUCTOR.find(value)?.let { return "$declared = ${it.groupValues[1]}(…)" }
            return LITERALS.firstOrNull { (literal, _) -> literal.matches(value) }?.let { (_, type) -> "$declared = <$type>" }
        }

        /** Where the `=` that starts a property's value is, or -1: not `==`, `!=`, `<=` or `>=`. */
        private fun assignment(code: String): Int = code.indices.firstOrNull { i ->
            code[i] == '=' && code.getOrNull(i + 1) != '=' && code.getOrNull(i - 1) !in setOf('=', '!', '<', '>')
        } ?: -1

        /** Names declared at the top level of the file: what other files can refer to. */
        fun topLevelNames(text: String): List<String> =
            text.lineSequence().filter { it.isNotEmpty() && !it[0].isWhitespace() }
                .mapNotNull { TOP_LEVEL_NAME.find(it.trim())?.groupValues?.get(1) }
                .distinct().toList()
    }
}
