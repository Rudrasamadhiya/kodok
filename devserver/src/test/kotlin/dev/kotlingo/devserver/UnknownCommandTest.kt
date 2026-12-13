package dev.kotlingo.devserver

import kotlin.test.Test
import kotlin.test.assertEquals

class UnknownCommandTest {

    @Test
    fun suggestsTheCommandThatWasMeant() {
        assertEquals("Unknown command \"strat\". Did you mean start? Run kotlingo --help for all commands.", unknownCommand("strat"))
        assertEquals("Unknown command \"doctr\". Did you mean doctor? Run kotlingo --help for all commands.", unknownCommand("doctr"))
        assertEquals("Unknown command \"Biuld\". Did you mean build? Run kotlingo --help for all commands.", unknownCommand("Biuld"))
    }

    @Test
    fun suggestsNothingWhenNothingIsClose() {
        assertEquals("Unknown command \"deploy\". Run kotlingo --help for all commands.", unknownCommand("deploy"))
    }
}
