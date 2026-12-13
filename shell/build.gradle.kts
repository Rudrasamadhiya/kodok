import groovy.json.JsonOutput
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.kotlingo.shell"
    compileSdk = libs.versions.shellCompileSdk.get().toInt()
    compileSdkMinor = libs.versions.shellCompileSdkMinor.get().toInt()

    defaultConfig {
        applicationId = "dev.kotlingo.shell"
        minSdk = libs.versions.shellMinSdk.get().toInt()
        targetSdk = libs.versions.shellTargetSdk.get().toInt()
        // One version for the app and the CLI, in gradle/libs.versions.toml; release tags must match it.
        versionName = libs.versions.kotlingo.get()
        // Grows with every version, as Google Play needs: 0.3.0 is 300, 1.2.3 is 10203.
        versionCode = versionName!!.split('.').map(String::toInt).let { (major, minor, patch) -> major * 10_000 + minor * 100 + patch }
    }

    buildTypes {
        release {
            // Loaded apps may call any class of the runtime below, so nothing can be shrunk away.
            isMinifyEnabled = false
            // Unsigned here: the release workflow signs it with the release key (see RELEASING.md).
        }
        // For Google Play: the release, without the permission to install apps (src/play).
        create("play") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
        }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":client"))
    implementation(libs.okhttp)

    // The Kotlin Go runtime: everything a loaded app can use. Adding a library here changes
    // the runtime id, and the dev server then asks for the new shell to be installed.
    implementation(project(":api"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.window.size)
    implementation(libs.compose.material3.navigation.suite)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.core.ktx)
    implementation(libs.window)
    implementation(libs.accompanist.adaptive)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    // Beyond Compose, SDK 1 carries what most apps reach for: camera, images, storage, media, QR codes.
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.datastore.preferences)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.zxing.core)

}

/**
 * Describes the runtime above for the dev server and for the shell itself (an id it sends in its
 * hello, packed as an asset). The manifest holds no absolute path, so an installed dev server works
 * on any computer: SDK files are relative to the Android SDK, found at run time, and the library jars
 * are copied next to the manifest, into lib/runtime-libs.
 */
abstract class KotlinGoRuntimeTask : DefaultTask() {
    @get:Input abstract val componentIds: ListProperty<String>
    @get:Input abstract val minSdk: Property<Int>
    /** Each library jar's `group:name:version`, by the jar's path. */
    @get:Input abstract val libraryComponents: MapProperty<String, String>

    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val libraries: ConfigurableFileCollection

    @get:InputFiles @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val bootClasspath: ConfigurableFileCollection

    @get:InputFile @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val aapt2: RegularFileProperty

    /** The SDK the paths above are made relative to. */
    @get:Internal abstract val sdkDirectory: DirectoryProperty

    @get:OutputDirectory abstract val assetsDir: DirectoryProperty
    /** runtime.json and lib/runtime-libs. */
    @get:OutputDirectory abstract val runtimeDir: DirectoryProperty

    @TaskAction
    fun write() {
        val fingerprint = (componentIds.get() + "minSdk=${minSdk.get()}").joinToString("\n")
        val id = sha256(fingerprint.toByteArray()).take(16)

        // Read by KotlinGoApplication.
        assetsDir.file("kotlingo-runtime-id").get().asFile.writeText(id)

        val out = runtimeDir.get().asFile
        out.deleteRecursively()
        val libsDir = out.resolve(RUNTIME_LIBS).apply { mkdirs() }
        // Many jars share a file name (classes.jar, api.jar), so each copy is named by its content.
        val copies = libraries.files.associateWith { jar ->
            val name = "${sha256(jar.readBytes()).take(10)}-${jar.name}"
            jar.copyTo(libsDir.resolve(name), overwrite = true)
            "$RUNTIME_LIBS/$name"
        }
        val libraryPaths = copies.values.sorted()
        val components = libraryComponents.get()
        val jarComponents = copies.mapNotNull { (jar, path) -> components[jar.absolutePath]?.let { path to it } }.toMap().toSortedMap()

        val sdk = sdkDirectory.get().asFile
        fun inSdk(file: File): String {
            val relative = file.relativeTo(sdk).invariantSeparatorsPath
            require(!relative.startsWith("..")) { "$file is not inside the Android SDK at $sdk" }
            return relative
        }
        val manifest = mapOf(
            "id" to id,
            "minSdk" to minSdk.get(),
            "bootClasspath" to bootClasspath.files.map(::inSdk),
            "libraries" to libraryPaths,
            // Which library each jar is, so an app that brings its own version of one can leave the shell's out.
            "libraryComponents" to jarComponents,
            // group:name:version of every library above: what a project needs beyond them is sent to the phone.
            "components" to componentIds.get(),
            // Without .exe: the dev server adds it on Windows.
            "aapt2" to inSdk(aapt2.get().asFile).removeSuffix(".exe"),
        )
        out.resolve("runtime.json").writeText(JsonOutput.prettyPrint(JsonOutput.toJson(manifest)))
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        const val RUNTIME_LIBS = "lib/runtime-libs"
    }
}

androidComponents {
    val sdk = sdkComponents
    val buildTools = android.buildToolsVersion
    val aapt2Executable = sdk.sdkDirectory.map { directory ->
        directory.file("build-tools/$buildTools/" + if (System.getProperty("os.name").startsWith("Windows")) "aapt2.exe" else "aapt2")
    }

    onVariants { variant ->
        fun classesJars(classpath: String) = configurations.named("${variant.name}$classpath").map { configuration ->
            configuration.incoming.artifactView {
                attributes { attribute(Attribute.of("artifactType", String::class.java), "android-classes-jar") }
            }.artifacts
        }
        // Compile flavour: unlike the runtime jars, these keep META-INF/*.kotlin_module,
        // without which Kotlin cannot find top-level functions such as Column or remember.
        val compileJars = classesJars("CompileClasspath")
        // Runtime flavour: what actually ships in the APK, so it decides the runtime id.
        val runtimeJars = classesJars("RuntimeClasspath")
        val runtimeTask = tasks.register<KotlinGoRuntimeTask>("kotlinGo${variant.name.replaceFirstChar(Char::uppercase)}Runtime") {
            libraries.from(compileJars.map { it.artifactFiles })
            libraryComponents.set(compileJars.map { jars ->
                jars.artifacts.associate { it.file.absolutePath to it.id.componentIdentifier.displayName }
            })
            componentIds.set(runtimeJars.flatMap { it.resolvedArtifacts }.map { artifacts ->
                artifacts.map { it.id.componentIdentifier.displayName }.distinct().sorted()
            })
            bootClasspath.from(sdk.bootClasspath)
            aapt2.set(aapt2Executable)
            minSdk.set(variant.minSdk.apiLevel)
            sdkDirectory.set(sdk.sdkDirectory)
            // Read by the dev server, and shipped with it: see devserver/build.gradle.kts.
            runtimeDir.set(layout.buildDirectory.dir("kotlingo/${variant.name}/runtime"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(runtimeTask, KotlinGoRuntimeTask::assetsDir)
    }
}
