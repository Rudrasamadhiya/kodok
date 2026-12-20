package dev.kodok.protocol

import kotlin.test.Test
import kotlin.test.assertEquals

class MessagesTest {

    @Test
    fun serverMessagesRoundTripWithTypeTag() {
        val messages = listOf(
            ServerMessage.Welcome("Hello"),
            ServerMessage.Rejected("old shell"),
            ServerMessage.Building,
            ServerMessage.BundleReady(
                id = "b1",
                parts = listOf(BundlePart(PartKind.Dex, "ab12", 2048), BundlePart(PartKind.Resources, "cd34", 9000)),
                buildMillis = 900,
            ),
            ServerMessage.Patch(id = "b2", onto = "b1", entry = "dev.kodok.reload.Edit1", parts = listOf(BundlePart(PartKind.Dex, "ef56", 512))),
            ServerMessage.BuildFailed(listOf(Diagnostic("Unresolved reference 'x'", "src/App.kt", 3, 9))),
        )
        for (message in messages) {
            val text = ProtocolJson.encodeToString(ServerMessage.serializer(), message)
            assertEquals(message, ProtocolJson.decodeFromString(ServerMessage.serializer(), text))
        }
    }

    @Test
    fun helloIsTaggedForOtherImplementations() {
        val text = ProtocolJson.encodeToString(
            ClientMessage.serializer(),
            ClientMessage.Hello(PROTOCOL_VERSION, runtimeId = "r1", device = "Pixel", takesPatches = true, running = "b1"),
        )
        assertEquals("""{"type":"hello","protocolVersion":$PROTOCOL_VERSION,"runtimeId":"r1","device":"Pixel","takesPatches":true,"running":"b1"}""", text)
    }

    @Test
    fun aKodokAppFromBeforePatchesGetsNone() {
        val text = """{"type":"hello","protocolVersion":$PROTOCOL_VERSION,"runtimeId":"r1","device":"Pixel"}"""
        assertEquals(
            ClientMessage.Hello(PROTOCOL_VERSION, runtimeId = "r1", device = "Pixel", takesPatches = false, running = null),
            ProtocolJson.decodeFromString(ClientMessage.serializer(), text),
        )
    }

    @Test
    fun partKindsUseShortNames() {
        val text = ProtocolJson.encodeToString(BundlePart.serializer(), BundlePart(PartKind.Resources, "h", 1))
        assertEquals("""{"kind":"resources","hash":"h","sizeBytes":1}""", text)
    }

    @Test
    fun diagnosticPrintsLikeACompiler() {
        assertEquals("src/App.kt:3:9: boom", Diagnostic("boom", "src/App.kt", 3, 9).toString())
        assertEquals("boom", Diagnostic("boom").toString())
    }

    @Test
    fun hashIsLowercaseSha256() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(ByteArray(0)),
        )
    }
}
