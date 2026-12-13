package dev.kotlingo.devserver.discovery

import org.w3c.dom.Element
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.exists

/**
 * The app's name as the phone shows it under the icon: the manifest's `android:label`, a string
 * resource looked up in the default `values` folders. Gradle's project name is often Android Studio's
 * "My Application" while the app is called something else.
 */
internal object AppLabel {

    fun of(manifest: Path, resourceFolders: List<Path>): String? {
        val application = parse(manifest)?.getElementsByTagName("application")?.item(0) as? Element ?: return null
        val label = application.getAttributeNS(ANDROID, "label").takeIf { it.isNotBlank() } ?: return null
        val name = STRING_REFERENCE.matchEntire(label)?.groupValues?.get(1) ?: return label
        // The app's own folders come last and win, as they do in a build.
        return resourceFolders.reversed().asSequence()
            .map { it.resolve("values") }
            .filter { it.exists() }
            .flatMap { values -> values.toFile().listFiles { file -> file.extension == "xml" }.orEmpty().sorted().asSequence() }
            .firstNotNullOfOrNull { file -> stringIn(file.toPath(), name) }
    }

    private fun stringIn(file: Path, name: String): String? {
        val strings = parse(file)?.getElementsByTagName("string") ?: return null
        return (0 until strings.length).map { strings.item(it) as Element }
            .firstOrNull { it.getAttribute("name") == name }
            ?.textContent?.trim()?.removeSurrounding("\"")?.replace("\\'", "'")
            ?.takeIf { it.isNotBlank() }
    }

    private fun parse(file: Path): Element? = runCatching {
        DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file.toFile()).documentElement
    }.getOrNull()

    private const val ANDROID = "http://schemas.android.com/apk/res/android"
    private val STRING_REFERENCE = Regex("""@string/(\w+)""")
}
