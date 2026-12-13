package dev.kotlingo.devserver

import dev.kotlingo.devserver.discovery.LauncherEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class LauncherEntryTest {

    private val activity = """
        class MainActivity : ComponentActivity() {
            override fun onCreate(savedInstanceState: Bundle?) {
                super.onCreate(savedInstanceState)
                lifecycleScope.launch { setWidgetPreviews() }
                setContent { App() }
            }

            @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
            suspend fun setWidgetPreviews() {
                if (ready()) GlanceAppWidgetManager(this@MainActivity).setWidgetPreviews(Receiver::class)
            }

            private fun ready(): Boolean = getSystemService(AppWidgetManager::class.java) != null
        }
    """.trimIndent()

    @Test
    fun theActivitysOwnFunctionsBecomeExtensionsOnTheActivity() {
        val functions = LauncherEntry.memberFunctions(activity, "MainActivity")
        assertEquals(setOf("setWidgetPreviews", "ready"), functions.keys)
        assertEquals(
            """
            @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
            private suspend fun androidx.activity.ComponentActivity.setWidgetPreviews() {
                if (ready()) GlanceAppWidgetManager(this@MainActivity).setWidgetPreviews(Receiver::class)
            }
            """.trimIndent(),
            functions.getValue("setWidgetPreviews"),
        )
        assertEquals(
            "private fun androidx.activity.ComponentActivity.ready(): Boolean = getSystemService(AppWidgetManager::class.java) != null",
            functions.getValue("ready"),
        )
    }

    @Test
    fun theActivitysOwnPropertiesBecomeLocalDeclarations() {
        val source = """
            class MainActivity : ComponentActivity() {
                private val dialogViewModel: DownloadDialogViewModel by viewModel()
                private lateinit var player: Player
                val greeting = "Hello"
                override fun onCreate(savedInstanceState: Bundle?) {
                    val local = 1
                }
            }
        """.trimIndent()
        assertEquals(
            mapOf(
                "dialogViewModel" to "val dialogViewModel: DownloadDialogViewModel by viewModel()",
                "player" to "lateinit var player: Player",
                "greeting" to "val greeting = \"Hello\"",
            ),
            LauncherEntry.memberProperties(source, "MainActivity"),
        )
    }
}
