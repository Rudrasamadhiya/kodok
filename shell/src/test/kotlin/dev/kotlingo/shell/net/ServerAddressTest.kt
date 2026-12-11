package dev.kotlingo.shell.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {

    @Test
    fun bareIpGetsTheDefaultPort() {
        assertEquals("192.168.1.5:8081", ServerAddress.parse("192.168.1.5").toString())
    }

    @Test
    fun typedPortIsKept() {
        assertEquals("192.168.1.5:9000", ServerAddress.parse(" 192.168.1.5:9000/ ").toString())
    }

    @Test
    fun fullUrlIsAccepted() {
        val address = ServerAddress.parse("http://localhost:8081/anything?x=1")!!
        assertEquals("localhost:8081", address.toString())
        assertEquals("http://localhost:8081/ws", address.socketUrl.toString())
        assertEquals("http://localhost:8081/parts/ab12", address.partUrl("ab12").toString())
    }

    @Test
    fun rejectsWhatIsNotAPlainHttpServer() {
        assertNull(ServerAddress.parse(""))
        assertNull(ServerAddress.parse("https://192.168.1.5:8081"))
        assertNull(ServerAddress.parse("not a host"))
    }
}
