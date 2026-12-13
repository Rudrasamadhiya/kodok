package dev.kotlingo.devserver.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

/**
 * The libraries built into the shell app, written by the shell's `kotlinGo<Variant>Runtime` task.
 * App code is compiled against exactly these, and only shells with the same [id] may load it.
 *
 * Paths are relative, so an installed dev server works on any computer: SDK files to the Android SDK
 * found at run time, library jars to the manifest's own folder.
 */
@Serializable
data class RuntimeManifest(
    val id: String,
    val minSdk: Int,
    /** android.jar and its companions, in the SDK: `platforms/android-37.2/android.jar`. */
    val bootClasspath: List<String>,
    /** Every library class jar the shell carries, next to the manifest: `lib/runtime-libs/…`. */
    val libraries: List<String>,
    /** The Android resource compiler in the SDK, without `.exe`: `build-tools/36.0.0/aapt2`. */
    val aapt2: String,
    /** `group:name:version` of the libraries the shell carries. */
    val components: List<String> = emptyList(),
    /** Each entry of [libraries]: the `group:name:version` it belongs to. */
    val libraryComponents: Map<String, String> = emptyMap(),
    @Transient private val sdk: Path = Path(""),
    @Transient private val home: Path = Path(""),
) {
    val bootClasspathFiles: List<Path> get() = bootClasspath.map(sdk::resolve)
    val libraryFiles: List<Path> get() = libraries.map(home::resolve)

    /** [libraryFiles], without the jars of the libraries whose `group:name` [leftOut] says. */
    fun libraryFiles(leftOut: (String) -> Boolean): List<Path> =
        libraries.filterNot { jar -> libraryComponents[jar]?.substringBeforeLast(':')?.let(leftOut) == true }.map(home::resolve)
    val androidJar: Path get() = bootClasspathFiles.first { it.fileName.toString() == "android.jar" }
    val aapt2File: Path get() = sdk.resolve(executable(aapt2))

    private val sdkFiles: List<String> get() = bootClasspath + executable(aapt2)

    /** The SDK packages the files above come from, as sdkmanager names them: `platforms;android-37.2`. */
    val sdkPackages: List<String> get() = sdkFiles.map(::packageOf).distinct()

    /** The packages in [sdkPackages] that the SDK this manifest was loaded with lacks. */
    fun missingSdkPackages(): List<String> = sdkFiles.filterNot { sdk.resolve(it).exists() }.map(::packageOf).distinct()

    companion object {
        private val isWindows = System.getProperty("os.name").startsWith("Windows")

        private fun executable(path: String) = if (isWindows) "$path.exe" else path

        private fun packageOf(sdkPath: String) = sdkPath.split('/').take(2).joinToString(";")

        /** Reads [file], resolving its SDK paths against [sdk]. */
        fun load(file: Path, sdk: Path): RuntimeManifest =
            Json.decodeFromString(serializer(), file.readText()).copy(sdk = sdk, home = file.toAbsolutePath().parent)
    }
}
