package dev.kodok.devserver

import dev.kodok.devserver.build.AppDexer
import dev.kodok.devserver.build.Dexer
import dev.kodok.devserver.build.JavaCompiler
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.outputStream
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.io.path.writeText
import kotlin.streams.asSequence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AppDexerTest {

    private val root: Path = Files.createTempDirectory("kodok-dex")
    private val classes = root.resolve("classes").createDirectories()
    private val platform = platformJar()

    private fun compile(vararg sources: Pair<String, String>) {
        val files = sources.map { (name, text) ->
            root.resolve("src/com/example").createDirectories().resolve("$name.java").also { it.writeText("package com.example; $text") }
        }
        assertIs<JavaCompiler.Result.Success>(JavaCompiler().compile(files, classes, listOf(classes)) { it.fileName.toString() })
    }

    /** A new one each time, as after a restart: only what is on disk is kept. */
    private fun dex(minApi: Int = 27, inputs: String = "setup"): List<String> {
        val result = AppDexer(Dexer(), root.resolve("dex")).dex(listOf(classes), listOf(platform), emptyList(), minApi, inputs)
        return assertIs<Dexer.Result.Success>(result).files.map { String(it, Charsets.ISO_8859_1) }
    }

    private fun defining(dex: List<String>, text: String) = dex.indices.filter { text in dex[it] }

    @Test
    fun aChangeReplacesOnlyItsOwnGroup() {
        compile(*(1..30).map { "Screen$it" to "class Screen$it { String text() { return \"old$it.\"; } }" }.toTypedArray())
        val before = dex()
        assertTrue(before.size > 5, "expected several groups, got ${before.size}")
        compile("Screen7" to "class Screen7 { String text() { return \"new7.\"; } }")
        val after = dex()
        assertEquals(1, before.indices.count { before[it] != after[it] })
        assertEquals(emptyList(), defining(after, "old7."))
        assertEquals(1, defining(after, "new7.").size)
        assertEquals(1, defining(after, "old8.").size)
    }

    @Test
    fun aDeletedClassIsGone() {
        compile("Kept" to "class Kept { String text() { return \"kept.\"; } }", "Gone" to "class Gone { String text() { return \"gone.\"; } }")
        assertEquals(1, defining(dex(), "gone.").size)
        classes.resolve("com/example/Gone.class").deleteExisting()
        val after = dex()
        assertEquals(emptyList(), defining(after, "gone."))
        assertEquals(1, defining(after, "kept.").size)
    }

    @Test
    fun nestedClassesStayWithTheirOuterClass() {
        assertEquals(AppDexer.group("com/example/Home"), AppDexer.group("com/example/Home\$Row\$1"))
        // Private members of each other, which only classes converted together may use on older Android versions.
        compile("Outer" to "class Outer { private int a; static class In { private int b; int sum(Outer o) { return o.a + b; } } int get(In i) { return i.b; } }")
        assertEquals(1, dex().size)
    }

    @Test
    fun otherLibrariesConvertEverythingAgain() {
        compile("A" to "class A { Runnable run() { return () -> System.gc(); } }")
        dex()
        val file = Files.walk(root.resolve("dex")).use { paths -> paths.asSequence().first { it.toString().endsWith("0.dex") } }
        val good = file.readBytes()
        file.writeText("stale")
        assertEquals("stale", dex().single()) // same classes, same setup: taken as it is
        dex(inputs = "other setup")
        assertTrue(good.contentEquals(file.readBytes()))
    }

    @Test
    fun beforeAndroid7EverythingIsConvertedTogether() {
        compile("Greets" to "interface Greets { default String hi() { return \"hi.\"; } }", "Person" to "class Person implements Greets {}")
        assertEquals(1, dex(minApi = 21).size)
        compile("Greets" to "interface Greets { default String hi() { return \"hi.\"; } default String bye() { return \"bye.\"; } }")
        assertEquals(1, defining(dex(minApi = 21), "bye.").size)
    }

    /** The few Java classes the code above uses, standing in for the Android SDK. */
    private fun platformJar(): Path = root.resolve("platform.jar").also { jar ->
        val base = FileSystems.getFileSystem(URI("jrt:/")).getPath("modules", "java.base")
        ZipOutputStream(jar.outputStream()).use { zip ->
            Files.walk(base.resolve("java/lang")).use { paths ->
                paths.asSequence().filter { it.toString().endsWith(".class") }.forEach {
                    zip.putNextEntry(ZipEntry(it.relativeTo(base).toString()))
                    zip.write(it.readBytes())
                    zip.closeEntry()
                }
            }
        }
    }
}
