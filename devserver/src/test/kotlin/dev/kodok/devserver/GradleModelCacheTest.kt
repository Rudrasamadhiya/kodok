package dev.kodok.devserver

import dev.kodok.devserver.discovery.GradleModelCache
import dev.kodok.devserver.discovery.ModuleModel
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GradleModelCacheTest {

    @TempDir
    lateinit var project: Path

    @Test
    fun readsTheSameModulesWhenBuildFilesAreUnchanged() {
        project.resolve("settings.gradle.kts").writeText("include(\":app\")")
        cache().write(modules)
        assertEquals(modules, cache().read())
    }

    @Test
    fun editingAModuleBuildScriptInvalidatesTheCache() {
        assertInvalidatedByEdit("app/build.gradle.kts")
    }

    @Test
    fun editingSettingsInvalidatesTheCache() {
        assertInvalidatedByEdit("settings.gradle.kts")
    }

    @Test
    fun editingGradlePropertiesInvalidatesTheCache() {
        assertInvalidatedByEdit("gradle.properties")
    }

    @Test
    fun editingTheVersionCatalogInvalidatesTheCache() {
        assertInvalidatedByEdit("gradle/libs.versions.toml")
    }

    @Test
    fun aNewerKodokAsksGradleAgain() {
        val script = project.resolve("init.gradle.kts")
        script.writeText("// before")
        cache().write(modules)
        assertEquals(modules, cache().read())
        script.writeText("// after")
        assertNull(cache().read())
    }

    @Test
    fun ignoresBuildScriptsUnderBuildOutputs() {
        val script = project.resolve("app/build/generated/build.gradle.kts")
        script.parent.createDirectories()
        script.writeText("// before")
        cache().write(modules)
        script.writeText("// after")
        assertEquals(modules, cache().read())
    }

    @Test
    fun returnsNullWhenTheCacheIsMissing() {
        assertNull(cache().read())
    }

    @Test
    fun returnsNullWhenTheCacheIsCorrupt() {
        cache().write(modules)
        project.resolve(".kodok/gradle-model.json").writeText("{")
        assertNull(cache().read())
    }

    private fun assertInvalidatedByEdit(path: String) {
        val file = project.resolve(path)
        file.parent.createDirectories()
        file.writeText("version = \"1\"")
        cache().write(modules)
        assertEquals(modules, cache().read())
        file.writeText("version = \"2\"")
        assertNull(cache().read())
    }

    private fun cache() = GradleModelCache(project, project.resolve("init.gradle.kts"), devClient = false)

    private val modules by lazy {
        val app = project.resolve("app")
        listOf(
            ModuleModel(
                path = ":app",
                kind = "application",
                projectName = "Sample",
                namespace = "com.example.app",
                minSdk = 24,
                projectDir = app.toString(),
                buildDir = app.resolve("build").toString(),
                sources = listOf(app.resolve("src/main/kotlin").toString()),
                resources = emptyList(),
            ),
        )
    }
}
