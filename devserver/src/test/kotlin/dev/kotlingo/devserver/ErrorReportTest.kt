package dev.kotlingo.devserver

import dev.kotlingo.devserver.build.ErrorReport
import dev.kotlingo.protocol.Diagnostic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ErrorReportTest {

    private val errors = listOf(
        Diagnostic("Unresolved reference 'title'.", "app/Main.kt", 12, 5),
        Diagnostic("Unresolved reference 'subtitle'.", "app/Main.kt", 13, 5),
        Diagnostic("Type mismatch: inferred type is Int but String was expected", "app/Inbox.kt", 4, 9),
    ) + (1..6).map { Diagnostic("Unresolved reference 'x$it'.", "app/Other.kt", it, 1) }

    @Test
    fun `groups errors by cause, keeping the order they appeared in`() {
        val report = ErrorReport(errors)
        assertEquals(listOf("Unresolved reference", "Type mismatch"), report.causes.map { it.name })
        assertEquals(8, report.causes.first().errors.size)
        assertEquals("9 errors in 3 files", report.summary())
    }

    @Test
    fun `shows the first five errors with a hint per cause`() {
        val details = ErrorReport(errors).details()
        assertEquals(5, details.lines().count { it.startsWith("      app/") })
        assertTrue("Check the spelling and imports" in details)
        assertTrue(details.endsWith("…and 4 more"))
    }

    @Test
    fun `tool errors lose their prefix and get a hint`() {
        val cause = ErrorReport.causeOf(Diagnostic("error: failed linking file resources."))
        assertEquals("failed linking file resources", cause)
        assertTrue(ErrorReport.hintFor(cause)!!.startsWith("A resource"))
    }
}
