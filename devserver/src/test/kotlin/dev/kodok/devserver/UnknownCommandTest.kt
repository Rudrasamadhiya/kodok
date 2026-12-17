package dev.kodok.devserver

import kotlin.test.Test
import kotlin.test.assertEquals

class UnknownCommandTest {

    @Test
    fun suggestsTheCommandThatWasMeant() {
        assertEquals("Unknown command \"strat\". Did you mean start? Run kodok --help for all commands.", unknownCommand("strat"))
        assertEquals("Unknown command \"doctr\". Did you mean doctor? Run kodok --help for all commands.", unknownCommand("doctr"))
        assertEquals("Unknown command \"Biuld\". Did you mean build? Run kodok --help for all commands.", unknownCommand("Biuld"))
    }

    @Test
    fun suggestsNothingWhenNothingIsClose() {
        assertEquals("Unknown command \"deploy\". Run kodok --help for all commands.", unknownCommand("deploy"))
    }
}
