package dev.kotlingo.devserver

import dev.kotlingo.devserver.build.Bundle
import dev.kotlingo.devserver.build.Part
import dev.kotlingo.devserver.build.entryAdapterSource
import dev.kotlingo.devserver.build.parseAapt2Errors
import dev.kotlingo.devserver.project.EntryFunction
import dev.kotlingo.devserver.server.BundleStore
import dev.kotlingo.protocol.Diagnostic
import dev.kotlingo.protocol.PartKind
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BuildPartsTest {

    private fun bundle(vararg bytes: Int) = Bundle(bytes.map { Part(PartKind.Dex, byteArrayOf(it.toByte())) })

    @Test
    fun entryFunctionSplitsPackageAndName() {
        assertEquals(EntryFunction("com.example.hello", "App"), EntryFunction.parse("com.example.hello.App"))
    }

    @Test
    fun entryFunctionNeedsAPackage() {
        assertFailsWith<IllegalArgumentException> { EntryFunction.parse("App") }
        assertFailsWith<IllegalArgumentException> { EntryFunction.parse("com.example.my-app.App") }
    }

    @Test
    fun adapterCallsTheEntryFunction() {
        val source = entryAdapterSource(EntryFunction("com.example.hello", "App"))
        assertTrue("package dev.kotlingo.generated" in source)
        assertTrue("class Entry : dev.kotlingo.api.KotlinGoEntry" in source)
        assertTrue("com.example.hello.App()" in source)
    }

    @Test
    fun adapterStartsTheAppsApplicationOnlyWhenItHasOne() {
        assertFalse("createApplication" in entryAdapterSource(EntryFunction("com.example.hello", "App")))
        val source = entryAdapterSource(EntryFunction("com.example.hello", "App", "kotlinGoCreateApplication"))
        assertTrue("com.example.hello.kotlinGoCreateApplication(base)" in source)
    }

    @Test
    fun bundleIdFollowsItsParts() {
        assertEquals(bundle(1, 2).id, bundle(1, 2).id)
        assertNotEquals(bundle(1, 2).id, bundle(1, 3).id)
    }

    @Test
    fun storeKeepsOnlyTheNewestBundles() {
        val store = BundleStore(capacity = 2)
        val (a, b, c) = listOf(bundle(1), bundle(2), bundle(3))
        listOf(a, b, c).forEach(store::put)
        assertNull(store.part(a.parts.single().hash))
        assertNotNull(store.part(b.parts.single().hash))
        assertNotNull(store.part(c.parts.single().hash))
    }

    @Test
    fun rebuildingSameCodeRefreshesItsAge() {
        val store = BundleStore(capacity = 2)
        val (a, b, c) = listOf(bundle(1), bundle(2), bundle(3))
        store.put(a)
        store.put(b)
        store.put(a) // same code built again: now the newest
        store.put(c)
        assertNotNull(store.part(a.parts.single().hash))
        assertNull(store.part(b.parts.single().hash))
    }

    @Test
    fun aapt2ErrorsPointAtTheirFile() {
        // aapt2 prints the platform's own absolute paths.
        val res = Path("app", "res").toAbsolutePath()
        val output = """
            ${res.resolve("values").resolve("strings.xml")}:7: error: unbound prefix.
            ${res.resolve("drawable").resolve("x.xml")}: error: file failed to compile.
            error: failed linking file resources.
        """.trimIndent()
        val display = { path: Path -> path.fileName.toString() }
        assertEquals(
            listOf(
                Diagnostic("unbound prefix.", "strings.xml", 7),
                Diagnostic("file failed to compile.", "x.xml", null),
            ),
            parseAapt2Errors(output, display),
        )
    }

    @Test
    fun unrecognisedAapt2OutputIsKept() {
        assertEquals(listOf(Diagnostic("aapt2 failed: boom")), parseAapt2Errors("boom\n", { it.toString() }))
    }
}
