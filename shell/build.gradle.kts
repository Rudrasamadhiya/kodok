import groovy.json.JsonOutput
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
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
        versionCode = 2
        versionName = "0.2.0"
    }

    buildTypes {
        release {
            // Loaded apps may call any class of the runtime below, so nothing can be shrunk away.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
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

    testImplementation(libs.junit)
}

/**
 * Describes the runtime above for the dev server (absolute jar paths to compile against, the
 * platform and aapt2 to build resources with) and for the shell itself (an id it sends in its
 * hello, packed as an asset).
 */
abstract class KotlinGoRuntimeTask : DefaultTask() {
    @get:Input abstract val componentIds: ListProperty<String>
    @get:Input abstract val minSdk: Property<Int>

    // Absolute: the manifest lists these paths, so moving a file must rerun the task.
    @get:InputFiles @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val libraries: ConfigurableFileCollection

    @get:InputFiles @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val bootClasspath: ConfigurableFileCollection

    @get:InputFile @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val aapt2: RegularFileProperty

    @get:OutputDirectory abstract val assetsDir: DirectoryProperty
    @get:OutputFile abstract val manifestFile: RegularFileProperty

    @TaskAction
    fun write() {
        val fingerprint = (componentIds.get() + "minSdk=${minSdk.get()}").joinToString("\n")
        val id = MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(16)

        // Read by KotlinGoApplication.
        assetsDir.file("kotlingo-runtime-id").get().asFile.writeText(id)

        manifestFile.get().asFile.writeText(
            JsonOutput.prettyPrint(
                JsonOutput.toJson(
                    mapOf(
                        "id" to id,
                        "minSdk" to minSdk.get(),
                        "bootClasspath" to bootClasspath.files.map { it.absolutePath },
                        "libraries" to libraries.files.map { it.absolutePath }.sorted(),
                        // group:name:version of every library above: what a project needs beyond them is sent to the phone.
                        "components" to componentIds.get(),
                        "aapt2" to aapt2.get().asFile.absolutePath,
                    ),
                ),
            ),
        )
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
            componentIds.set(runtimeJars.flatMap { it.resolvedArtifacts }.map { artifacts ->
                artifacts.map { it.id.componentIdentifier.displayName }.distinct().sorted()
            })
            bootClasspath.from(sdk.bootClasspath)
            aapt2.set(aapt2Executable)
            minSdk.set(variant.minSdk.apiLevel)
            // Read by the dev server; the path is set in devserver/build.gradle.kts.
            manifestFile.set(layout.buildDirectory.file("kotlingo/${variant.name}/runtime.json"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(runtimeTask, KotlinGoRuntimeTask::assetsDir)
    }
}
