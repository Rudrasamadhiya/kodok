package dev.kotlingo.devserver.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.name
import kotlin.io.path.readText

/**
 * The libraries built into the shell app, written by the shell's `kotlinGo<Variant>Runtime` task.
 * App code is compiled against exactly these, and only shells with the same [id] may load it.
 */
@Serializable
data class RuntimeManifest(
    val id: String,
    val minSdk: Int,
    /** android.jar and its companions: the platform API. */
    val bootClasspath: List<String>,
    /** Every library class jar the shell carries. */
    val libraries: List<String>,
    /** The Android resource compiler from the SDK the shell was built with. */
    val aapt2: String,
    /** `group:name:version` of the libraries the shell carries. */
    val components: List<String> = emptyList(),
) {
    val bootClasspathFiles: List<Path> get() = bootClasspath.map(::Path)
    val libraryFiles: List<Path> get() = libraries.map(::Path)
    val androidJar: Path get() = bootClasspathFiles.first { it.name == "android.jar" }
    val aapt2File: Path get() = Path(aapt2)

    companion object {
        fun load(file: Path): RuntimeManifest =
            Json.decodeFromString(serializer(), file.readText())
    }
}
