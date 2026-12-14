package dev.kotlingo.devserver

import dev.kotlingo.devserver.build.IncrementalPlan
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class IncrementalPlanTest {

    private fun sameShape(before: String, after: String) =
        assertEquals(IncrementalPlan.signature(before), IncrementalPlan.signature(after), "$before\n→\n$after")

    private fun newShape(before: String, after: String) =
        assertNotEquals(IncrementalPlan.signature(before), IncrementalPlan.signature(after), "$before\n→\n$after")

    @Test
    fun aThemeColorIsItsFileAlone() {
        sameShape("val Purple80 = Color(0xFFD0BCFF)", "val Purple80 = Color(0xFF6650A4)")
        sameShape("val Accent: Color = Color.Red", "val Accent: Color = Color.Blue")
        sameShape("val Typography = Typography(\n    bodyLarge = TextStyle(fontSize = 16.sp),\n)", "val Typography = Typography(\n    bodyLarge = TextStyle(fontSize = 18.sp),\n)")
    }

    @Test
    fun literalsKeepTheirType() {
        sameShape("val title = \"Track Attendance\"", "val title = \"Track your classes\"")
        sameShape("val pages = 3", "val pages = 4")
        newShape("val pages = 3", "val pages = 3.5")
        newShape("val pages = 3", "val pages = \"three\"")
    }

    @Test
    fun aValueThatCouldChangeTheTypeCounts() {
        newShape("val pages = listOf(1, 2)", "val pages = listOf(\"a\")")
        newShape("val accent = Color.Red", "val accent = Color.Blue")
    }

    @Test
    fun constantsAreCompiledIntoTheirCallers() {
        newShape("const val LIMIT = 3", "const val LIMIT = 4")
    }

    @Test
    fun privateDeclarationsAreTheirFileAlone() {
        sameShape(
            "private val DarkColors = darkColorScheme(primary = Purple80)\n\n@Composable\nfun AppTheme(content: @Composable () -> Unit) {}",
            "private val DarkColors = darkColorScheme(\n    primary = Pink80,\n)\n\n@Composable\nfun AppTheme(content: @Composable () -> Unit) {}",
        )
        sameShape("private fun helper(a: Int) = a", "private fun helper(a: Int, b: Int) = a + b")
        newShape("fun helper(a: Int) = a", "fun helper(a: Int, b: Int) = a + b")
    }

    @Test
    fun aColorEditCompilesOneFile() {
        val plan = IncrementalPlan(Files.createTempDirectory("plan").resolve("state.json"))
        val colors = Path("Color.kt")
        val theme = Path("Theme.kt")
        val screen = Path("Screen.kt")
        val before = mapOf(
            colors to "val Purple80 = Color(0xFFD0BCFF)",
            theme to "@Composable\nfun AppTheme() { MaterialTheme(colorScheme = darkColorScheme(primary = Purple80)) }",
            screen to "@Composable\nfun Screen() { AppTheme() }",
        )
        plan.commit(before, "setup")
        val after = before + (colors to "val Purple80 = Color(0xFF6650A4)")
        assertEquals(IncrementalPlan.Plan.Partial(listOf(colors)), plan.plan(after, "setup", outputExists = true))
    }
}
