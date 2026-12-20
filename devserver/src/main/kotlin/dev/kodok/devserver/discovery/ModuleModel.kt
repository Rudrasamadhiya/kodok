package dev.kodok.devserver.discovery

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText

/** One Android module as the project's Gradle build describes it, written by `kodokModel`. */
@Serializable
data class ModuleModel(
    /** The Gradle path, like `:app`. */
    val path: String,
    /** `application` or `library`. */
    val kind: String,
    /** The root project's name, as settings.gradle names it. */
    val projectName: String,
    val namespace: String,
    val minSdk: Int,
    /** The API level it compiles against; null when Gradle could not say. */
    val compileSdk: Int? = null,
    /** The Kotlin Gradle plugin's version, like 2.3.21; null when Gradle could not say. */
    val kotlinVersion: String? = null,
    /** The app's application id, `com.example.app`; null for library modules. */
    val applicationId: String? = null,
    val projectDir: String,
    val buildDir: String,
    /** Kotlin and Java source folders, generated ones included. */
    val sources: List<String>,
    /**
     * The folders among [sources] a Kotlin Multiplatform module shares with other platforms (commonMain), in
     * layers: each one builds on those before it. Empty for any other module.
     */
    val commonSources: List<List<String>> = emptyList(),
    /** Resource folders in layers, lowest priority first. */
    val resources: List<List<String>>,
    /** Asset folders, lowest priority first. */
    val assets: List<String> = emptyList(),
    /** The merged manifest of an application module. */
    val manifest: String? = null,
    /** Kotlin compiler plugins the module applies: compose, serialization, parcelize. */
    val kotlinPlugins: List<String> = emptyList(),
    /** Gradle plugins that change the app's code at build time, by display name. */
    val buildTimePlugins: List<String> = emptyList(),
    /** For the application module: every external library it runs with. */
    val libraries: List<LibraryModel> = emptyList(),
    /** The app's R class as Gradle compiled it; only asked for by `kodok start --dev-client`. */
    val rClassJar: String? = null,
    /** Kodok's own dev client code: a development build runs it from the APK, never from the dev server. */
    val devClientCode: Boolean = false,
) {
    val isApplication: Boolean get() = kind == "application"
    val buildPath: Path get() = Path(buildDir)
    val sourcePaths: List<Path> get() = sources.map(::Path)

    /** Source folders the developer edits: generated ones live in the build folder. */
    val editedSources: List<Path> get() = sourcePaths.filterNot { it.startsWith(buildPath) }
    val resourceFolders: List<Path> get() = resources.flatten().map(::Path)
    val assetFolders: List<Path> get() = assets.map(::Path)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun load(file: Path): ModuleModel = json.decodeFromString(serializer(), file.readText())
    }
}

/** An external library, or a module of the project that comes as a jar, as Gradle resolved it for the app. */
@Serializable
data class LibraryModel(
    /** `group:name:version`, or `project :path` for a module. */
    val id: String,
    /** Class jars the app runs with. */
    val jars: List<String>,
    /** Class jars to compile against; empty for libraries only needed at run time. */
    val compileJars: List<String> = emptyList(),
    /** Android resource folders of an AAR. */
    val resources: List<String> = emptyList(),
    /** Asset folders of an AAR, opened with `context.assets`. */
    val assets: List<String> = emptyList(),
    val manifest: String? = null,
    /** Whether it carries native (.so) libraries. */
    val nativeCode: Boolean = false,
) {
    /** `group:name`: the library regardless of version. */
    val key: String get() = if (isModule) id else id.substringBeforeLast(':')
    val version: String get() = if (isModule) "" else id.substringAfterLast(':')

    /** A module of the app's own build: never one the Kodok app carries, whatever its name. */
    val isModule: Boolean get() = isModule(id)

    companion object {
        /** Gradle names a module `project :shared`, and since 9.6 `project ':shared'`. */
        fun isModule(id: String): Boolean = id.startsWith("project ")
    }
}
