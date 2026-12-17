package dev.kodok.devserver

import dev.kodok.devserver.build.JavaCompiler
import dev.kodok.devserver.discovery.LauncherEntry
import dev.kodok.devserver.project.EntryFunction
import dev.kodok.devserver.project.Project
import dev.kodok.devserver.project.ProjectLibraries
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class JavaSourcesTest {

    private val root: Path = Files.createTempDirectory("kodok-java")

    private fun file(relative: String, text: String): Path =
        root.resolve(relative).also { it.parent.createDirectories(); it.writeText(text.trimIndent()) }

    private fun project(vararg sourceRoots: String) = Project(
        root = root,
        name = "Java",
        entry = EntryFunction("com.example", "App"),
        sourceRoots = sourceRoots.map(root::resolve),
        resources = null,
        libraries = ProjectLibraries.NONE,
        kotlinPlugins = emptyList(),
        watchedRoots = emptyList(),
    )

    @Test
    fun javacCompilesTheAppsJava() {
        val source = file(
            "src/com/example/Greeter.java",
            """
            package com.example;
            import java.util.List;
            public final class Greeter {
                public record Name(String value) {}
                public static String greet(List<String> names) {
                    return "Hello, " + String.join(" and ", names.stream().map(n -> n.toUpperCase()).toList());
                }
            }
            """,
        )
        val output = root.resolve("out").createDirectories()
        val result = JavaCompiler().compile(listOf(source), output, emptyList()) { it.fileName.toString() }
        assertIs<JavaCompiler.Result.Success>(result)
        assertTrue(output.resolve("com/example/Greeter.class").exists())
        assertTrue(output.resolve("com/example/Greeter\$Name.class").exists())
    }

    @Test
    fun javacErrorsNameTheFileAndLine() {
        val source = file(
            "src/com/example/Broken.java",
            """
            package com.example;
            public final class Broken {
                int count = "three";
            }
            """,
        )
        val result = JavaCompiler().compile(listOf(source), root.resolve("out").createDirectories(), emptyList()) { it.fileName.toString() }
        val error = assertIs<JavaCompiler.Result.Failure>(result).errors.single()
        assertEquals("Broken.java", error.file)
        assertEquals(3, error.line)
    }

    @Test
    fun javaUsesClassesOnTheClasspath() {
        val helper = file("lib/com/example/Helper.java", "package com.example; public final class Helper { public static int twice(int x) { return 2 * x; } }")
        val compiled = root.resolve("lib-out").createDirectories()
        assertIs<JavaCompiler.Result.Success>(JavaCompiler().compile(listOf(helper), compiled, emptyList()) { it.toString() })

        val user = file("src/com/example/User.java", "package com.example; final class User { int four() { return Helper.twice(2); } }")
        val result = JavaCompiler().compile(listOf(user), root.resolve("out").createDirectories(), listOf(compiled)) { it.toString() }
        assertIs<JavaCompiler.Result.Success>(result)
    }

    @Test
    fun noJavaFilesIsNothingToDo() {
        assertIs<JavaCompiler.Result.Success>(JavaCompiler().compile(emptyList(), root, emptyList()) { it.toString() })
    }

    @Test
    fun projectCompilesItsJavaButNotTheClassesKodokMakes() {
        file("src/com/example/Model.java", "package com.example; public class Model {}")
        file("src/com/example/App.kt", "package com.example")
        // Kodok makes the R classes from the resources, and writes a plain BuildConfig again in Kotlin.
        file("generated/com/example/R.java", "package com.example; public final class R {}")
        file(
            "generated/com/example/BuildConfig.java",
            """
            package com.example;
            public final class BuildConfig {
              public static final boolean DEBUG = Boolean.parseBoolean("true");
            }
            """,
        )
        // One Kodok can't write in Kotlin is compiled as Java.
        file(
            "generated/com/other/BuildConfig.java",
            """
            package com.other;
            public final class BuildConfig {
              public static final java.util.List<String> NAMES = java.util.List.of("a");
            }
            """,
        )
        val java = project("src", "generated", "missing").javaSources().map { root.relativize(it).toString().replace('\\', '/') }
        assertEquals(listOf("generated/com/other/BuildConfig.java", "src/com/example/Model.java"), java)
        assertEquals(listOf("src/com/example/App.kt"), project("src", "generated").kotlinSources().map { root.relativize(it).toString().replace('\\', '/') })
    }

    @Test
    fun savingAJavaFileStartsABuild() {
        assertTrue(project("src").isBuildInput(root.resolve("src/com/example/Model.java")))
    }

    @Test
    fun aFirstScreenInJavaPointsToADevelopmentBuild() {
        val manifest = file(
            "AndroidManifest.xml",
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
              <application>
                <activity android:name=".MainActivity" android:exported="true">
                  <intent-filter>
                    <action android:name="android.intent.action.MAIN" />
                    <category android:name="android.intent.category.LAUNCHER" />
                  </intent-filter>
                </activity>
              </application>
            </manifest>
            """,
        )
        file("src/com/example/MainActivity.java", "package com.example; public class MainActivity extends android.app.Activity {}")
        val error = assertFailsWith<IllegalArgumentException> { LauncherEntry.find(manifest, "com.example", listOf(root.resolve("src"))) }
        assertTrue("MainActivity, the app's first screen, is written in Java" in error.message.orEmpty(), error.message)
        assertTrue("kodok start --dev-client" in error.message.orEmpty(), error.message)
    }
}
