package dev.kodok.reload

import dev.kodok.devserver.discovery.AndroidSdk
import dev.kodok.devserver.project.RuntimeManifest
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Runs small apps and edits them while they run. A case holds the versions of one app; after each edit, the objects
 * made by the first version have to give what the case says, or for `?` what a fresh start of the same code gives.
 *
 * `reload/fuzz.py` makes up random cases: `gradlew :devserver:test --tests '*EngineTest*' -Pkodok.reloadCases=<file>`.
 */
class EngineTest {

    @Test fun classes() = run("cases")
    @Test fun families() = run("family")
    @Test fun attacks() = run("attack")
    @Test fun moreAttacks() = run("attack-more")
    @Test fun screens() = run("compose")
    @Test fun attackedScreens() = run("attack-compose")

    @Test fun casesFromAFile() {
        System.getProperty("kodok.test.reloadCases")?.let { run(Path(it)) }
    }

    private fun run(name: String) = run(reload.resolve("cases/$name.txt"))

    private class Step(val expected: String, val refused: Boolean, val source: String)
    private class Case(val name: String, val id: String, val steps: List<Step>)

    private fun read(file: Path): List<Case> = file.readText().replace("\r\n", "\n").split(Regex("(?m)^## ")).drop(1).mapIndexed { index, text ->
        val steps = text.substringAfter('\n').split(Regex("(?m)^=== \\d+ ")).drop(1).map { step ->
            val head = step.substringBefore('\n')
            Step(head.substringAfter(' '), head.startsWith("refused"), step.substringAfter('\n'))
        }
        Case(text.substringBefore('\n').trim(), "c$index", steps)
    }

    private fun run(file: Path) {
        val cases = read(file)
        assertTrue(cases.isNotEmpty(), "No cases in $file")
        val work = Files.createTempDirectory("kodok-reload")
        val builds = (0 until cases.maxOf { it.steps.size }).map { compileStep(cases, it, work) }
        val failures = cases.mapNotNull { case -> problems(case, builds.map { it.getValue(case.id) }).takeIf { it.isNotEmpty() }?.let { "${case.name}\n    " + it.joinToString("\n    ") } }
        if (failures.isNotEmpty()) fail("${failures.size} of ${cases.size} failed:\n" + failures.joinToString("\n"))
    }

    /** One version of all cases at once, each in its own package. */
    private fun compileStep(cases: List<Case>, step: Int, work: Path): Map<String, Map<String, ByteArray>> {
        val sources = work.resolve("src$step").createDirectories()
        for (case in cases) case.steps.getOrNull(step)?.let { sources.resolve("${case.id}.kt").writeText("@file:JvmName(\"Top\")\npackage ${case.id}\n" + it.source) }
        val out = compile(sources, work.resolve("out$step"), listOf(host) + libraries)
        return cases.associate { case -> case.id to classesIn(out, case.id) }
    }

    private fun classesIn(root: Path, folder: String): Map<String, ByteArray> {
        if (!root.resolve(folder).exists()) return emptyMap()
        return Files.walk(root.resolve(folder)).use { paths -> paths.filter { it.extension == "class" }.toList() }
            .associate { root.relativize(it).invariantSeparatorsPathString.removeSuffix(".class") to it.readBytes() }
    }

    private fun problems(case: Case, builds: List<Map<String, ByteArray>>): List<String> {
        screens("forgetAll")
        val problems = mutableListOf<String>()
        fun fresh(index: Int): String {
            val type = Memory(builds[index], shared).loadClass("${case.id}.Case")
            return type.getMethod("run").invoke(type.getDeclaredConstructor().newInstance()).toString()
        }
        try {
            val engine = Engine(library, builds[0])
            var loader: ClassLoader = Memory(engine.start, shared)
            val type = loader.loadClass("${case.id}.Case")
            val app = type.getDeclaredConstructor().newInstance()
            fun check(index: Int) {
                val wanted = case.steps[index].expected.let { if (it == "?") fresh(index) else it }
                val got = type.getMethod("run").invoke(app).toString()
                if (got != wanted) problems += "version ${index + 1}: expected $wanted, got $got"
            }
            check(0)
            for ((index, step) in case.steps.withIndex().drop(1)) when (val outcome = engine.update(builds[index])) {
                is Outcome.Refused -> if (!step.refused || step.expected !in outcome.reason) problems += "version ${index + 1}: refused: ${outcome.reason}"
                else -> {
                    if (step.refused) {
                        problems += "version ${index + 1}: was not refused"
                        continue
                    }
                    if (outcome is Outcome.Patch) {
                        loader = Memory(outcome.classes, loader)
                        loader.loadClass(outcome.entry.replace('/', '.')).getMethod("apply").invoke(null)
                        screens("refreshAll")
                    }
                    check(index)
                }
            }
        } catch (e: Throwable) {
            val cause = generateSequence(e) { it.cause }.last()
            problems += "$cause\n        " + cause.stackTrace.take(7).joinToString("\n        ")
        }
        return problems
    }

    /** The test screens' own class lives beside the cases', not beside this one. */
    private fun screens(call: String) {
        shared.loadClass("host.Tree").getMethod(call).invoke(null)
    }

    private class Memory(private val classes: Map<String, ByteArray>, parent: ClassLoader) : ClassLoader(parent) {
        override fun findClass(name: String): Class<*> {
            val bytes = classes[name.replace('.', '/')] ?: throw ClassNotFoundException(name)
            return defineClass(name, bytes, 0, bytes.size)
        }
    }

    private companion object {
        val reload: Path = Path(System.getProperty("kodok.test.reload"))
        val runtime = RuntimeManifest.load(Path(System.getProperty("kodok.test.runtime")), AndroidSdk.find(Path(System.getProperty("kodok.test.root"))).root)
        val libraries: List<Path> = runtime.libraryFiles
        val plugin: String = System.getProperty("kodok.test.composePlugin")

        /** A screen of nothing but text, for the real Compose runtime to draw on. */
        val host: Path = compile(reload.resolve("host"), Files.createTempDirectory("kodok-reload-host"), libraries)
        val library = Library(listOf(host) + libraries)
        /** What every case shares. Android's own classes come last: all they do is throw. */
        val shared = URLClassLoader((listOf(host) + libraries + listOf(runtime.androidJar)).map { it.toUri().toURL() }.toTypedArray(), ClassLoader.getPlatformClassLoader())

        fun compile(sources: Path, out: Path, classpath: List<Path>): Path {
            System.setProperty("kotlin.environment.keepalive", "true")
            out.createDirectories()
            val log = ByteArrayOutputStream()
            val result = K2JVMCompiler().exec(
                PrintStream(log), "-no-stdlib", "-no-reflect", "-nowarn", "-jvm-target", "17", "-module-name", "app",
                "-cp", classpath.joinToString(File.pathSeparator), "-Xplugin=$plugin",
                "-P", "plugin:androidx.compose.compiler.plugins.kotlin:featureFlag=-OptimizeNonSkippingGroups",
                "-d", out.toString(), sources.toString(),
            )
            check(result.code == 0) { "$sources does not compile:\n$log" }
            return out
        }
    }
}
