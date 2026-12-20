package dev.kodok.devserver.build

import dev.kodok.devserver.project.EntryFunction
import dev.kodok.devserver.project.Project
import dev.kodok.devserver.project.RuntimeManifest
import dev.kodok.protocol.Diagnostic
import dev.kodok.protocol.ENTRY_CLASS
import dev.kodok.protocol.PartKind
import dev.kodok.protocol.sha256Hex
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.streams.asSequence
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

/** One downloadable piece of a build, named by the hash of its bytes. */
class Part(val kind: PartKind, val bytes: ByteArray) {
    val hash: String = sha256Hex(bytes)
}

/**
 * A compiled app, ready for the phone: its code, the libraries the shell lacks, and its resources.
 * With a [patch], only the code that turns the build before into this one.
 */
class Bundle(val parts: List<Part>, val patch: Patch? = null) {
    /** [entry]: the class whose `apply()` switches the app running [onto] over. */
    class Patch(val onto: Bundle, val entry: String)

    val id: String = sha256Hex((listOfNotNull(patch?.onto?.id) + parts.map { it.hash }).joinToString("\n").toByteArray())

    /** This build and those it is a patch onto, back to the whole app. */
    val line: Sequence<Bundle> get() = generateSequence(this) { it.patch?.onto }
}

sealed interface BuildOutcome {
    val total: Duration

    class Success(
        val bundle: Bundle,
        /** What was compiled, like "2 files: Inbox.kt, Theme.kt". */
        val compiled: String,
        val resources: Duration,
        val compile: Duration,
        val dex: Duration,
        val warnings: Int,
        override val total: Duration,
        /** For the developer, about code that went into the running app. */
        val notes: List<String> = emptyList(),
        /** Why the app has to start again; null when it doesn't, or a whole app was asked for. */
        val restarts: String? = null,
    ) : BuildOutcome

    class Failure(val errors: List<Diagnostic>, override val total: Duration) : BuildOutcome
}

/**
 * Resources → R classes; source → class files → DEX. Only files whose code changed, and files that
 * use what changed, are compiled again: the rest keep their class files from the last build, also
 * across restarts. Not thread-safe: run one build at a time.
 */
class BuildPipeline(
    private val project: Project,
    private val runtime: RuntimeManifest,
    /** Kotlin compiler plugin jars the project's code needs. */
    private val compilerPlugins: List<Path>,
    private val resourceCompiler: ResourceCompiler,
    private val compiler: KotlinCompiler,
    private val dexer: Dexer,
    private val javaCompiler: JavaCompiler = JavaCompiler(),
    /** Whether edits may go into the running app. Not in a development build, which restarts. */
    liveEdits: Boolean = false,
) {
    private val classesDir: Path = project.workDir.resolve("classes")
    private val partialDir: Path = project.workDir.resolve("classes-partial")
    private val javaClassesDir: Path = project.workDir.resolve("classes-java")
    /** The Java files the last successful build compiled, and a hash of their text: Java is compiled again when either changes. */
    private val javaRecord: Path = project.workDir.resolve("java.txt")
    private val generatedDir: Path = project.workDir.resolve("generated")
    private val incremental = IncrementalPlan(project.workDir.resolve("incremental.json"))
    private val libraries = LibraryDexer(runtime, dexer, project.workDir.resolve("libraries"))

    private val appDexer = AppDexer(dexer, project.workDir.resolve("dex"))

    private val liveCode = if (liveEdits) LiveCode(dexer, appDexer, project.workDir.resolve("live")) else null
    /** The last good build, and what it was made with. */
    private var last: Bundle? = null
    private var lastSurroundings = ""

    /** [whole]: the whole app, not a patch for the one that runs. */
    fun build(whole: Boolean = true): BuildOutcome {
        val start = TimeSource.Monotonic.markNow()
        fun fail(errors: List<Diagnostic>) = BuildOutcome.Failure(errors, start.elapsedNow())

        val (resources, resourceTime) = measureTimedValue {
            project.resources?.let { resourceCompiler.build(it, project::displayPath) }
        }
        if (resources is ResourceCompiler.Result.Failure) return fail(resources.errors)
        val compiledResources = resources as ResourceCompiler.Result.Success?
        val rClasses = listOfNotNull(compiledResources?.rClasses)

        val generated = try {
            writeGeneratedSources()
        } catch (e: IllegalArgumentException) {
            return fail(listOf(Diagnostic(e.message ?: "Could not generate the app's entry")))
        }
        val sources = (project.kotlinSources() + generated).associateWith { it.readText() }
        val dev = project.devClient
        // A development build has the app's own libraries and R class; the Kodok app has its runtime.
        val libraryJars = dev?.let { it.compileJars + listOf(it.rClassJar) } ?: (runtime.libraryFiles(project.libraries::replaces) + project.libraries.compileJars)
        val classpath = rClasses + runtime.bootClasspathFiles + libraryJars
        val setup = sha256Hex(
            (classpath.map { it.toString() } + compilerPlugins.map { it.toString() } + compiledResources?.rSignature.orEmpty() + (if (liveCode != null) "live edits 1" else ""))
                .joinToString("\n").toByteArray(),
        )
        val javaFiles = project.javaSources()
        val java = JavaState.of(javaFiles, setup)
        val lastJava = JavaState.read(javaRecord)
        val kotlinPlan = incremental.plan(sources, setup, classesDir.exists())
        // Kotlin code compiles against the Java files' declarations: one added or deleted means compiling it all.
        // A changed one may have changed what Kotlin code calls: compiling only the Java would leave that unchecked.
        val plan = when {
            kotlinPlan is IncrementalPlan.Plan.Full -> kotlinPlan
            lastJava?.files.orEmpty() != java.files -> IncrementalPlan.Plan.Full("Java files added or deleted")
            lastJava != null && lastJava.hash != java.hash && sources.isNotEmpty() -> IncrementalPlan.Plan.Full("a Java file changed")
            else -> kotlinPlan
        }
        // Java code may use any Kotlin class, so it is compiled again whenever any code changed.
        val compileJava = javaFiles.isNotEmpty() && (plan != IncrementalPlan.Plan.UpToDate || lastJava != java || !classesDir.exists())

        val (compiled, compileTime) = measureTimedValue {
            when (val kotlin = compile(plan, sources.keys.toList(), javaFiles, classpath)) {
                is Compiled.Failure -> kotlin
                is Compiled.Done -> if (!compileJava) kotlin else compileJava(javaFiles, classpath, kotlin)
            }
        }
        val (description, warnings) = when (compiled) {
            is Compiled.Failure -> return fail(compiled.errors)
            is Compiled.Done -> compiled.description to compiled.warnings
        }

        val dexStart = TimeSource.Monotonic.markNow()
        val minSdk = dev?.minSdk ?: runtime.minSdk
        val libraryParts = when (val result = libraries.parts(project.libraries.runtimeJars, project.libraries::replaces)) {
            is LibraryDexer.Result.Failure -> return fail(result.errors.map { it.copy(message = "Library: ${it.message}") })
            is LibraryDexer.Result.Success -> result.parts
        }
        val others = libraryParts + listOfNotNull(compiledResources?.let { Part(PartKind.Resources, it.table) })
        val surroundings = (listOf(setup) + others.map { it.hash }).joinToString("\n")
        val around = LiveCode.Surroundings(rClasses, runtime.bootClasspathFiles, libraryJars, minSdk, setup)
        val before = last
        val change = when {
            liveCode == null || whole || before == null -> null
            surroundings != lastSurroundings -> LiveCode.Result.NoPatch("the app's resources or libraries changed")
            else -> liveCode.patch(classesDir, around)
        }
        val restarts = (change as? LiveCode.Result.NoPatch)?.reason
        val bundle = when {
            change is LiveCode.Result.Patch -> Bundle(change.dex.map { Part(PartKind.Dex, it) }, Bundle.Patch(before!!, change.entry))
            change is LiveCode.Result.NoPatch && restarts == null -> before!!
            else -> {
                val dexed = liveCode?.whole(classesDir, around)?.dex
                    ?: appDexer.dex(listOf(classesDir) + rClasses, runtime.bootClasspathFiles, libraryJars, minSdk, "$setup|$minSdk")
                when (dexed) {
                    is Dexer.Result.Failure -> return fail(dexed.errors).also { last = null }
                    is Dexer.Result.Success -> Bundle(dexed.files.map { Part(PartKind.Dex, it) } + others)
                }
            }
        }
        last = bundle
        lastSurroundings = surroundings
        val dexTime = dexStart.elapsedNow()

        incremental.commit(sources, setup)
        java.write(javaRecord)
        val notes = (change as? LiveCode.Result.Patch)?.notes.orEmpty()
        return BuildOutcome.Success(bundle, description, resourceTime, compileTime, dexTime, warnings, start.elapsedNow(), notes, restarts)
    }

    private sealed interface Compiled {
        class Done(val description: String, val warnings: Int) : Compiled
        class Failure(val errors: List<Diagnostic>) : Compiled
    }

    /** The app's Java files, compiled against its Kotlin classes, then put among them. */
    @OptIn(ExperimentalPathApi::class)
    private fun compileJava(files: List<Path>, classpath: List<Path>, kotlin: Compiled.Done): Compiled {
        if (javaClassesDir.exists()) javaClassesDir.deleteRecursively()
        javaClassesDir.createDirectories()
        return when (val result = javaCompiler.compile(files, javaClassesDir, listOf(classesDir) + classpath, project::displayPath)) {
            is JavaCompiler.Result.Failure -> Compiled.Failure(result.errors)
            is JavaCompiler.Result.Success -> {
                copyClasses(javaClassesDir, classesDir)
                val java = if (files.size == 1) "1 Java file" else "${files.size} Java files"
                val described = if (kotlin.description == UP_TO_DATE) java else "${kotlin.description} + $java"
                Compiled.Done(described, kotlin.warnings + result.warnings)
            }
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private fun compile(plan: IncrementalPlan.Plan, all: List<Path>, java: List<Path>, classpath: List<Path>): Compiled {
        val options = KotlinCompiler.Options(classpath = classpath, moduleName = MODULE_NAME, jvmTarget = "17", plugins = compilerPlugins, kotlinVersion = project.kotlinVersion, liveEdits = liveCode != null)
        return when (plan) {
            IncrementalPlan.Plan.UpToDate -> Compiled.Done(UP_TO_DATE, 0)
            is IncrementalPlan.Plan.Full -> {
                if (classesDir.exists()) classesDir.deleteRecursively()
                classesDir.createDirectories()
                // An app written in Java alone, run as a development build: javac compiles all of it.
                if (all.isEmpty()) return Compiled.Done(UP_TO_DATE, 0)
                // The Java files are read, not compiled, by the Kotlin compiler: Kotlin code sees their declarations.
                when (val result = compiler.compile(all + java, classesDir, options.copy(layers = project.layers(all)), project::displayPath)) {
                    // A half-written classes folder must not be built on next time.
                    is KotlinCompiler.Result.Failure -> Compiled.Failure(result.errors).also { classesDir.deleteRecursively() }
                    is KotlinCompiler.Result.Success -> Compiled.Done("${if (all.size == 1) "the Kotlin file" else "all ${all.size} files"} (${plan.reason})", result.warnings)
                }
            }
            is IncrementalPlan.Plan.Partial -> {
                // Compiled beside the kept classes, which stand in for every other file; copied over only on success.
                // Classes of declarations removed from these files stay behind, unused, until the next full build.
                if (partialDir.exists()) partialDir.deleteRecursively()
                partialDir.createDirectories()
                val partialOptions = options.copy(classpath = listOf(classesDir) + classpath, friendPaths = listOf(classesDir), layers = project.layers(plan.files))
                when (val result = compiler.compile(plan.files + java, partialDir, partialOptions, project::displayPath)) {
                    is KotlinCompiler.Result.Failure -> Compiled.Failure(result.errors)
                    is KotlinCompiler.Result.Success -> {
                        copyClasses(partialDir, classesDir)
                        Compiled.Done(plan.files.joinToString(prefix = "${plan.files.size} of ${all.size} files: ") { it.name }, result.warnings)
                    }
                }
            }
        }
    }

    /**
     * Writes Kodok's generated sources and removes ones no longer generated. Files are only
     * rewritten when their text changes, so an unchanged entry does not count as an edit.
     */
    private fun writeGeneratedSources(): List<Path> {
        generatedDir.createDirectories()
        val wanted = project.generatedSources()
        generatedDir.listDirectoryEntries("*.kt").filter { it.name !in wanted }.forEach { it.deleteIfExists() }
        return wanted.map { (name, text) ->
            generatedDir.resolve(name).also { file -> if (!file.exists() || file.readText() != text) file.writeText(text) }
        }
    }

    /**
     * Copies a partial compile's classes over the kept ones. Its package index (the .kotlin_module file in META-INF,
     * how the compiler finds top-level functions) lists only the files just compiled, so it is kept
     * beside the full one rather than over it: the compiler reads every index in the folder.
     */
    private fun copyClasses(from: Path, to: Path) {
        Files.walk(from).use { paths ->
            paths.asSequence().filter { it.isRegularFile() }.forEach { file ->
                var relative = from.relativize(file).toString()
                if (file.name.endsWith(".kotlin_module")) relative = relative.replace(".kotlin_module", "-${sha256Hex(Files.readAllBytes(file)).take(12)}.kotlin_module")
                val target = to.resolve(relative)
                target.parent.createDirectories()
                Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private companion object {
        const val MODULE_NAME = "kodok_app"
        const val UP_TO_DATE = "no code changes"
    }
}

/** The app's Java files and the text they had, with the build setup: what the Java classes were compiled from. */
internal data class JavaState(val files: List<String>, val hash: String) {
    fun write(file: Path) = file.writeText((listOf(hash) + files).joinToString("\n"))

    companion object {
        fun of(files: List<Path>, setup: String) = JavaState(
            files.map(Path::toString),
            sha256Hex((listOf(setup) + files.map { "$it\n${it.readText()}" }).joinToString("\u0000").toByteArray()),
        )

        /** What the last successful build compiled; null when nothing was recorded. */
        fun read(file: Path): JavaState? = if (!file.exists()) null else file.readText().lines().filter(String::isNotEmpty)
            .takeIf { it.isNotEmpty() }?.let { JavaState(it.drop(1), it.first()) }
    }
}

internal fun entryAdapterSource(entry: EntryFunction): String {
    val adapterPackage = ENTRY_CLASS.substringBeforeLast('.')
    val adapterName = ENTRY_CLASS.substringAfterLast('.')
    return """
        |// Generated by Kodok. Do not edit.
        |package $adapterPackage
        |
        |class $adapterName : dev.kodok.api.KodokEntry {
        |    @androidx.compose.runtime.Composable
        |    override fun Content() {
        |        ${entry.packageName}.${entry.functionName}()
        |    }
        |${entry.applicationFunction?.let { function -> """
        |    override fun createApplication(base: android.content.Context): android.app.Application =
        |        ${entry.packageName}.$function(base)
        |""" }.orEmpty()}}
        |""".trimMargin()
}
