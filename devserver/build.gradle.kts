import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

/** Kotlin compiler plugins handed to the embedded compiler at run time, for projects that use them. */
val compilerPlugins: Configuration = configurations.create("compilerPlugins") { isTransitive = false }

dependencies {
    implementation(project(":protocol"))
    implementation(libs.kotlin.compiler.embeddable)
    implementation(libs.r8)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.compression)
    implementation(libs.coroutines.core)
    implementation(libs.jmdns)
    implementation(libs.zxing.core)
    runtimeOnly(libs.slf4j.nop)
    compilerPlugins(libs.kotlin.compose.compiler.plugin)
    compilerPlugins(libs.kotlin.serialization.compiler.plugin)
    compilerPlugins(libs.kotlin.parcelize.compiler.plugin)

    testImplementation(kotlin("test"))
}

tasks.test { useJUnitPlatform() }

application {
    mainClass.set("dev.kotlingo.devserver.MainKt")
    applicationName = "kotlingo"
    // The compiler keeps big caches; the default heap on small machines is too tight.
    applicationDefaultJvmArgs = listOf("-Xmx1g", "-XX:+UseSerialGC", "-Dstdout.encoding=UTF-8")
}

// The dev client is published to a Maven folder first; it ships in devclient/.
tasks.named("installDist") { dependsOn(":protocol:publish", ":client:publish", ":devclient:publish") }
tasks.named("distZip") { dependsOn(":protocol:publish", ":client:publish", ":devclient:publish") }

// An installed dev server (gradlew :devserver:installDist) finds its compiler plugins next to `lib`.
distributions.main {
    contents {
        // The Maven folder `kotlingo build development` adds dev.kotlingo:devclient from.
        into("devclient") { from(rootProject.layout.buildDirectory.dir("devclient-repo")) }
        from(compilerPlugins) { into("plugins") }
        // What the Kotlin Go app carries, so code is compiled against exactly that.
        from(files(project(":shell").layout.buildDirectory.file("kotlingo/debug/runtime.json")).builtBy(":shell:kotlinGoDebugRuntime"))
    }
}

// `gradlew :devserver:run --args="start examples/hello"`: paths are relative to the repository root.
tasks.named<JavaExec>("run") {
    val runtimeManifest = project(":shell").layout.buildDirectory.file("kotlingo/debug/runtime.json")
    dependsOn(":shell:kotlinGoDebugRuntime")
    workingDir = rootDir
    inputs.files(compilerPlugins)
    jvmArgumentProviders += CommandLineArgumentProvider {
        listOf(
            "-Dkotlingo.runtimeManifest=${runtimeManifest.get().asFile.absolutePath}",
            "-Dkotlingo.compilerPlugins=${compilerPlugins.files.joinToString(File.pathSeparator) { it.absolutePath }}",
        )
    }
}
