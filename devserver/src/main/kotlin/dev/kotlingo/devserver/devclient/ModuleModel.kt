package dev.kotlingo.devserver.devclient

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText

/** One Android module as the project's Gradle build describes it, written by `kotlingoModel`. */
@Serializable
data class ModuleModel(
    /** The Gradle path, like `:app`. */
    val path: String,
    /** `application` or `library`. */
    val kind: String,
    val variant: String,
    val namespace: String,
    val applicationId: String? = null,
    val minSdk: Int,
    val projectDir: String,
    val buildDir: String,
    /** Kotlin and Java source folders, generated ones included. */
    val sources: List<String>,
    /** Resource folders in layers, lowest priority first. */
    val resources: List<List<String>>,
    /** android.jar and its companions. */
    val bootClasspath: List<String>,
    /** Everything else Gradle compiled this module against. */
    val classpath: List<String>,
    /** Where Gradle put this module's compiled classes. */
    val classes: List<String>,
    /** Null for a module without Kotlin. */
    val kotlin: KotlinSettings? = null,
    /** The merged manifest of an application module. */
    val manifest: String? = null,
    /** The folder Gradle builds an application module's APK into. */
    val apkFolder: String? = null,
) {
    val isApplication: Boolean get() = kind == "application"

    /** The API level an application targets, from its merged manifest. */
    val targetSdk: Int?
        get() = manifest?.let { TARGET_SDK.find(Path(it).readText())?.groupValues?.get(1)?.toIntOrNull() }
    val buildPath: Path get() = Path(buildDir)
    val classesPaths: List<Path> get() = classes.map(::Path)

    /** Source folders the developer edits: generated ones live in the build folder. */
    val editedSources: List<Path> get() = sources.map(::Path).filterNot { it.startsWith(buildPath) }
    val resourceFolders: List<Path> get() = resources.flatten().map(::Path)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val TARGET_SDK = Regex("""android:targetSdkVersion="(\d+)"""")

        fun load(file: Path): ModuleModel = json.decodeFromString(serializer(), file.readText())
    }
}

/** How Gradle compiles a module's Kotlin. */
@Serializable
data class KotlinSettings(
    val moduleName: String,
    val jvmTarget: String,
    val optIn: List<String> = emptyList(),
    val freeCompilerArgs: List<String> = emptyList(),
    val friendPaths: List<String> = emptyList(),
    /** Compiler plugins by short name: compose, serialization, parcelize. */
    val plugins: List<String> = emptyList(),
    /** KSP or kapt run on this module. */
    val annotationProcessing: Boolean = false,
)
