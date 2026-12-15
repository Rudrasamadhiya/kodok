package dev.kotlingo.devserver

import dev.kotlingo.devserver.discovery.AppLabel
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppLabelTest {

    @TempDir
    lateinit var project: Path

    @Test
    fun readsALiteralLabel() {
        assertEquals("My App", AppLabel.of(manifest("My App"), emptyList()))
    }

    @Test
    fun resolvesAStringResource() {
        val app = resources("app", "Notes")
        assertEquals("Notes", AppLabel.of(manifest("@string/app_name"), listOf(app)))
    }

    @Test
    fun appResourcesOverrideLibraryResources() {
        val library = resources("library", "Library")
        val app = resources("app", "Notes")
        assertEquals("Notes", AppLabel.of(manifest("@string/app_name"), listOf(library, app)))
    }

    @Test
    fun unescapesApostrophesInStringResources() {
        val app = resources("app", "Rudra\\'s App")
        assertEquals("Rudra's App", AppLabel.of(manifest("@string/app_name"), listOf(app)))
    }

    @Test
    fun returnsNullWhenTheApplicationHasNoLabel() {
        assertNull(AppLabel.of(manifest(), emptyList()))
    }

    @Test
    fun returnsNullWhenTheReferencedStringIsMissing() {
        val app = resources("app", "Notes")
        assertNull(AppLabel.of(manifest("@string/missing"), listOf(app)))
    }

    private fun manifest(label: String? = null): Path {
        val attribute = label?.let { " android:label=\"$it\"" }.orEmpty()
        return project.resolve("AndroidManifest.xml").apply {
            writeText(
                """
                <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                    <application$attribute />
                </manifest>
                """.trimIndent(),
            )
        }
    }

    private fun resources(module: String, appName: String): Path {
        val res = project.resolve("$module/res")
        res.resolve("values").createDirectories().resolve("strings.xml").writeText(
            """<resources><string name="app_name">$appName</string></resources>""",
        )
        return res
    }
}
