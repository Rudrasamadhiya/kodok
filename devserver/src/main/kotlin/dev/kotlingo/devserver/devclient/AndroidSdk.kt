package dev.kotlingo.devserver.devclient

import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.isDirectory

/** The Android SDK a project builds with, found the way Android Studio and Gradle look for it. */
class AndroidSdk private constructor(val root: Path, private val declaredByProject: Boolean) {

    val adb: Path get() = root.resolve("platform-tools").resolve(if (isWindows) "adb.exe" else "adb")

    /** Environment for the project's Gradle: points it at this SDK when the project does not say where one is. */
    val gradleEnvironment: Map<String, String>
        get() = if (declaredByProject) emptyMap() else mapOf("ANDROID_HOME" to root.toString())

    companion object {
        private val isWindows = System.getProperty("os.name").startsWith("Windows")

        fun find(projectRoot: Path): AndroidSdk {
            localPropertiesSdk(projectRoot)?.let { return AndroidSdk(it, declaredByProject = true) }
            listOf("ANDROID_HOME", "ANDROID_SDK_ROOT").firstNotNullOfOrNull { System.getenv(it) }?.let(::Path)?.takeIf { it.isDirectory() }
                ?.let { return AndroidSdk(it, declaredByProject = true) }
            val home = Path(System.getProperty("user.home"))
            val default = when {
                isWindows -> Path(System.getenv("LOCALAPPDATA") ?: home.resolve("AppData/Local").toString(), "Android", "Sdk")
                System.getProperty("os.name").startsWith("Mac") -> home.resolve("Library/Android/sdk")
                else -> home.resolve("Android/Sdk")
            }
            require(default.isDirectory()) {
                "No Android SDK found. Install Android Studio, or set ANDROID_HOME, or add sdk.dir to local.properties"
            }
            return AndroidSdk(default, declaredByProject = false)
        }

        private fun localPropertiesSdk(projectRoot: Path): Path? {
            val file = projectRoot.resolve("local.properties")
            if (!file.exists()) return null
            val properties = Properties().apply { file.inputStream().use(::load) }
            return properties.getProperty("sdk.dir")?.let(::Path)?.takeIf { it.isDirectory() }
        }
    }
}
