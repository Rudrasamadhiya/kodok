package dev.kotlingo.devserver.discovery

import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries

/** The Android SDK a project builds with, found the way Android Studio and Gradle look for it. */
class AndroidSdk private constructor(val root: Path, private val declaredByProject: Boolean) {

    /** Environment for the project's Gradle: points it at this SDK when the project does not say where one is. */
    val gradleEnvironment: Map<String, String>
        get() = if (declaredByProject) emptyMap() else mapOf("ANDROID_HOME" to root.toString())

    companion object {
        private val os = System.getProperty("os.name")
        private val isWindows = os.startsWith("Windows")
        private val home = Path(System.getProperty("user.home"))

        /** Where `kotlingo setup` installs an SDK when the computer has none. */
        val kotlingoSdk: Path = home.resolve(".kotlingo/android-sdk")

        /** The SDK for [projectRoot], or null when this computer has none: then run `kotlingo setup`. */
        fun findOrNull(projectRoot: Path): AndroidSdk? {
            localPropertiesSdk(projectRoot)?.let { return AndroidSdk(it, declaredByProject = true) }
            listOf("ANDROID_HOME", "ANDROID_SDK_ROOT").firstNotNullOfOrNull { System.getenv(it) }?.let(::Path)
                ?.takeIf { it.isDirectory() }?.let { return AndroidSdk(it, declaredByProject = true) }
            return usualPlaces().firstOrNull { it.isDirectory() }?.let { AndroidSdk(it, declaredByProject = false) }
        }

        fun find(projectRoot: Path): AndroidSdk = requireNotNull(findOrNull(projectRoot)) {
            "No Android SDK found. Run kotlingo setup to install one, or set ANDROID_HOME"
        }

        /** Android Studio's default folder, then SDKs a packaged (Microsoft Store) app installed, then Kotlin Go's own. */
        private fun usualPlaces(): List<Path> = buildList {
            when {
                isWindows -> {
                    val local = Path(System.getenv("LOCALAPPDATA") ?: home.resolve("AppData/Local").toString())
                    add(local.resolve("Android/Sdk"))
                    // A packaged app's writes to %LOCALAPPDATA% are redirected into its own folder.
                    local.resolve("Packages").takeIf { it.isDirectory() }?.listDirectoryEntries()?.sorted()
                        ?.forEach { add(it.resolve("LocalCache/Local/Android/Sdk")) }
                }
                os.startsWith("Mac") -> add(home.resolve("Library/Android/sdk"))
                else -> add(home.resolve("Android/Sdk"))
            }
            add(kotlingoSdk)
        }

        private fun localPropertiesSdk(projectRoot: Path): Path? {
            val file = projectRoot.resolve("local.properties")
            if (!file.exists()) return null
            val properties = Properties().apply { file.inputStream().use(::load) }
            return properties.getProperty("sdk.dir")?.let(::Path)?.takeIf { it.isDirectory() }
        }
    }
}
