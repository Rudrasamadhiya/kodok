package dev.kodok.devserver

import dev.kodok.devserver.build.IncrementalPlan
import dev.kodok.devserver.build.KotlinCompiler
import dev.kodok.devserver.discovery.GradleApp
import dev.kodok.devserver.discovery.LibraryModel
import dev.kodok.devserver.discovery.LibraryPlan
import dev.kodok.devserver.discovery.ModuleModel
import dev.kodok.devserver.project.EntryFunction
import dev.kodok.devserver.project.Project
import dev.kodok.devserver.project.ProjectLibraries
import dev.kodok.devserver.project.RuntimeManifest
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.outputStream
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MultiplatformTest {

    @TempDir
    lateinit var root: Path

    private fun file(path: String, text: String): Path =
        root.resolve(path).also { it.parent.createDirectories(); it.writeText(text) }

    private val common get() = file("commonMain/Platform.kt", "package app\nexpect fun platform(): String\nexpect class Store() { fun size(): Int }")
    private val android get() = file("androidMain/Platform.android.kt", "package app\nactual fun platform(): String = \"Android\"\nactual class Store { actual fun size() = 1 }")
    private val screen get() = file("commonMain/Screen.kt", "package app\nfun title(): String {\n    return \"On \" + platform() + Store().size()\n}")
    private val activity get() = file("app/Main.kt", "package app\nval shown = title()")

    private fun project() = Project(
        root = root,
        name = "Test",
        entry = EntryFunction("app", "App"),
        sourceRoots = listOf("commonMain", "androidMain", "app").map(root::resolve),
        resources = null,
        libraries = ProjectLibraries.NONE,
        kotlinPlugins = emptyList(),
        watchedRoots = emptyList(),
        commonLayers = listOf(listOf(root.resolve("commonMain"))),
    )

    /** This JDK's basic classes in a jar, as android.jar has them: the compiler is told to use no JDK. */
    private val jdk: Path by lazy {
        val base = FileSystems.getFileSystem(URI("jrt:/")).getPath("modules/java.base")
        root.resolve("jdk.jar").also { jar ->
            ZipOutputStream(jar.outputStream()).use { zip ->
                listOf("lang", "io", "util").forEach { name ->
                    Files.list(base.resolve("java/$name")).use { files ->
                        files.filter { it.toString().endsWith(".class") }.forEach { file ->
                            zip.putNextEntry(ZipEntry(base.relativize(file).toString()))
                            Files.copy(file, zip)
                        }
                    }
                }
            }
        }
    }

    private fun compile(sources: List<Path>, output: Path, before: List<Path> = emptyList()): KotlinCompiler.Result {
        val libraries = System.getProperty("java.class.path").split(File.pathSeparator).map(::Path).filter { "kotlin-stdlib" in it.toString() }
        val options = KotlinCompiler.Options(
            classpath = before + libraries + listOf(jdk),
            moduleName = "test",
            jvmTarget = "17",
            plugins = emptyList(),
            friendPaths = before,
            layers = project().layers(sources),
        )
        return KotlinCompiler().compile(sources, output.createDirectories(), options) { it.fileName.toString() }
    }

    private fun assertCompiles(result: KotlinCompiler.Result) =
        assertEquals(emptyList(), (result as? KotlinCompiler.Result.Failure)?.errors.orEmpty())

    @Test
    fun sharedCodeComesBeforeAndroidCode() {
        assertEquals(listOf(listOf(common, screen), listOf(android, activity)), project().layers(listOf(android, common, activity, screen)))
        assertEquals(listOf(listOf(activity)), project().layers(listOf(activity)))
    }

    @Test
    fun modulesShareTheirLayers() {
        assertEquals(
            listOf(listOf(Path("a/common"), Path("b/common")), listOf(Path("b/mobile"))),
            GradleApp.mergeLayers(listOf(listOf(listOf("a/common")), emptyList(), listOf(listOf("b/common"), listOf("b/mobile")))),
        )
        assertEquals(emptyList(), GradleApp.mergeLayers(listOf(emptyList())))
    }

    @Test
    fun compilesExpectWithItsActualThenEitherAlone() {
        val classes = root.resolve("classes")
        assertCompiles(compile(listOf(common, screen, android, activity), classes))
        assertTrue(classes.resolve("app/ScreenKt.class").exists())
        // A save in a shared file that only uses platform(), then one in the file declaring it.
        assertCompiles(compile(listOf(screen), root.resolve("second"), listOf(classes)))
        assertCompiles(compile(listOf(common, screen, android), root.resolve("third"), listOf(classes)))
    }

    @Test
    fun anExpectIsCompiledWithItsActual() {
        val others = (1..6).map { file("app/Other$it.kt", "package app\nval other$it = $it") }
        val sources = (listOf(common, android, screen, activity) + others).associateWith { it.toFile().readText() }
        val plan = IncrementalPlan(root.resolve("incremental.json")).apply { commit(sources, "setup") }
        val edited = sources + (android to sources.getValue(android).replace("\"Android\"", "\"Android 16\""))
        val partial = assertIs<IncrementalPlan.Plan.Partial>(plan.plan(edited, "setup", outputExists = true))
        assertTrue(common in partial.files && android in partial.files)
        assertTrue(others.none { it in partial.files })
        // Shared code without expect or actual still compiles alone.
        val onlyScreen = sources + (screen to sources.getValue(screen).replace("\"On \"", "\"Running on \""))
        assertEquals(IncrementalPlan.Plan.Partial(listOf(screen)), plan.plan(onlyScreen, "setup", outputExists = true))
    }

    @Test
    fun aModuleIsNeverOneOfKodoksOwn() {
        val runtime = RuntimeManifest("id", 27, emptyList(), emptyList(), "aapt2", components = listOf("project ':api'", "a:b:1.0"))
        val app = ModuleModel(
            path = ":app", kind = "application", projectName = "Test", namespace = "app", minSdk = 27, projectDir = "app", buildDir = "app/build",
            sources = emptyList(), resources = emptyList(),
            libraries = listOf("project :shared", "project ':data'", "project :api", "a:b:1.0").map { LibraryModel(it, listOf("$it.jar")) },
        )
        val plan = LibraryPlan.of(app, runtime)
        assertEquals(listOf("project :shared", "project ':data'", "project :api"), plan.sent.map { it.id })
        assertEquals(listOf("a:b:1.0"), plan.builtIn.map { it.id })
    }
}
