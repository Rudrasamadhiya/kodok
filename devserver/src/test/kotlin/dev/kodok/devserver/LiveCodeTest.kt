package dev.kodok.devserver

import dev.kodok.devserver.build.AppDexer
import dev.kodok.devserver.build.Bundle
import dev.kodok.devserver.build.Dexer
import dev.kodok.devserver.build.JavaCompiler
import dev.kodok.devserver.build.LiveCode
import dev.kodok.devserver.build.Part
import dev.kodok.devserver.discovery.AndroidSdk
import dev.kodok.devserver.project.RuntimeManifest
import dev.kodok.devserver.server.BuildState
import dev.kodok.devserver.server.BundleStore
import dev.kodok.protocol.PartKind
import dev.kodok.protocol.ServerMessage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration

class LiveCodeTest {

    private val root: Path = Files.createTempDirectory("kodok-live")
    private val classes = root.resolve("classes").createDirectories()
    private val runtime = RuntimeManifest.load(Path(System.getProperty("kodok.test.runtime")), AndroidSdk.find(Path(System.getProperty("kodok.test.root"))).root)
    private val around = LiveCode.Surroundings(emptyList(), runtime.bootClasspathFiles, emptyList(), 27, "setup")
    private val live = LiveCode(Dexer(), AppDexer(Dexer(), root.resolve("dex")), root.resolve("live"))

    private fun compile(text: String) {
        val file = root.resolve("Home.java").also { it.writeText(text) }
        assertIs<JavaCompiler.Result.Success>(JavaCompiler().compile(listOf(file), classes, listOf(classes)) { it.fileName.toString() })
    }

    @Test
    fun anEditIsAPatchAndOneThatCannotBeSaysWhy() {
        compile("class Home { String text() { return \"old\"; } }")
        assertIs<Dexer.Result.Success>(live.whole(classes, around).dex)
        assertNull(assertIs<LiveCode.Result.NoPatch>(live.patch(classes, around)).reason)

        compile("class Home { String text() { return \"new\"; } String more() { return \"more\"; } }")
        assertEquals("dev.kodok.reload.Edit1", assertIs<LiveCode.Result.Patch>(live.patch(classes, around)).entry)
        compile("class Home { String text() { return \"newer\"; } String more() { return \"more\"; } }")
        assertEquals("dev.kodok.reload.Edit2", assertIs<LiveCode.Result.Patch>(live.patch(classes, around)).entry)

        compile("class Home extends Thread { String text() { return \"newer\"; } }")
        assertNotNull(assertIs<LiveCode.Result.NoPatch>(live.patch(classes, around)).reason)
        // The whole app again, and patches go onto that one.
        assertIs<Dexer.Result.Success>(live.whole(classes, around).dex)
        compile("class Home extends Thread { String text() { return \"newest\"; } }")
        assertEquals("dev.kodok.reload.Edit1", assertIs<LiveCode.Result.Patch>(live.patch(classes, around)).entry)
    }

    private fun part(byte: Int) = listOf(Part(PartKind.Dex, byteArrayOf(byte.toByte())))
    private val whole = Bundle(part(0))
    private val first = Bundle(part(1), Bundle.Patch(whole, "Edit1"))
    private val second = Bundle(part(2), Bundle.Patch(first, "Edit2"))
    private fun messages(bundle: Bundle, running: String?) = BuildState.Ready(bundle, Duration.ZERO, emptyList()).messagesFor(running)

    @Test
    fun aPhoneGetsThePatchesItMissed() {
        fun entries(running: String?) = messages(second, running)?.map { assertIs<ServerMessage.Patch>(it).entry }
        assertEquals(listOf("Edit2"), entries(first.id))
        assertEquals(listOf("Edit1", "Edit2"), entries(whole.id))
        assertEquals(listOf("Edit2"), entries(second.id), "up to date: only told that the build is done")
        assertNull(entries(null), "a phone that runs nothing needs the whole app")
        assertNull(entries("another build"))
        assertIs<ServerMessage.BundleReady>(messages(whole, null)!!.single())
    }

    @Test
    fun theSameEditTwiceIsTwoBuilds() {
        assertEquals(2, setOf(first.id, Bundle(part(1), Bundle.Patch(second, "Edit3")).id).size)
    }

    @Test
    fun patchesStayToDownload() {
        val store = BundleStore(capacity = 1)
        listOf(whole, first, second).forEach(store::put)
        assertNotNull(store.part(first.parts.single().hash))
        assertNotNull(store.part(whole.parts.single().hash))
    }
}
