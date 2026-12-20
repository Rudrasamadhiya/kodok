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
    implementation(libs.asm.commons)
    implementation(libs.asm.util)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.compression)
    implementation(libs.coroutines.core)
    implementation(libs.serialization.json)
    implementation(libs.jmdns)
    implementation(libs.zxing.core)
    runtimeOnly(libs.slf4j.nop)
    compilerPlugins(libs.kotlin.compose.compiler.plugin)
    compilerPlugins(libs.kotlin.serialization.compiler.plugin)
    compilerPlugins(libs.kotlin.parcelize.compiler.plugin)

    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    maxHeapSize = "1200m" // the Kotlin compiler runs in it
    // EngineTest says in the message which cases failed, and how.
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    val reload = layout.projectDirectory.dir("src/test/reload")
    val runtimeManifest = project(":shell").layout.buildDirectory.file("kodok/debug/runtime/runtime.json")
    val moreCases = providers.gradleProperty("kodok.reloadCases")
    val root = rootDir
    dependsOn(":shell:kodokDebugRuntime")
    inputs.dir(reload)
    inputs.files(compilerPlugins)
    inputs.file(runtimeManifest)
    inputs.property("reloadCases", moreCases.orElse(""))
    jvmArgumentProviders += CommandLineArgumentProvider {
        listOf(
            "-Dkodok.test.root=$root",
            "-Dkodok.test.reload=${reload.asFile}",
            "-Dkodok.test.runtime=${runtimeManifest.get().asFile}",
            "-Dkodok.test.composePlugin=${compilerPlugins.files.single { "compose" in it.name }}",
        ) + listOfNotNull(moreCases.orNull?.let { "-Dkodok.test.reloadCases=$it" })
    }
}

// kodok --version reads this.
tasks.jar { manifest { attributes("Implementation-Version" to libs.versions.kodok.get()) } }

application {
    mainClass.set("dev.kodok.devserver.MainKt")
    applicationName = "kodok"
    // The compiler keeps big caches; the default heap on small machines is too tight.
    applicationDefaultJvmArgs = listOf("-Xmx1g", "-XX:+UseSerialGC", "-Dstdout.encoding=UTF-8")
}

// What the Kodok app carries (runtime.json and lib/runtime-libs), so code is compiled against exactly that.
val shellRuntime = files(project(":shell").layout.buildDirectory.dir("kodok/debug/runtime")).builtBy(":shell:kodokDebugRuntime")

// An installed dev server must work on any computer: fail the build if runtime.json names an absolute path.
val checkPortableRuntime by tasks.registering {
    val manifest = project(":shell").layout.buildDirectory.file("kodok/debug/runtime/runtime.json")
    dependsOn(":shell:kodokDebugRuntime")
    inputs.file(manifest)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val json = groovy.json.JsonSlurper().parse(manifest.get().asFile) as Map<String, Any>
        val paths = listOf("bootClasspath", "libraries").flatMap { json.getValue(it) as List<String> } + (json.getValue("aapt2") as String)
        val absolute = paths.filter { File(it).isAbsolute || it.startsWith("/") || it.startsWith("\\") || Regex("^[A-Za-z]:").containsMatchIn(it) }
        check(absolute.isEmpty()) { "runtime.json must hold relative paths only, but has:\n" + absolute.joinToString("\n") }
    }
}
tasks.named("check") { dependsOn(checkPortableRuntime) }

// The dev client is published to a Maven folder first; it ships in devclient/.
tasks.named("installDist") { dependsOn(":protocol:publish", ":client:publish", ":devclient:publish", checkPortableRuntime) }
tasks.named("distZip") { dependsOn(":protocol:publish", ":client:publish", ":devclient:publish", checkPortableRuntime) }
tasks.named("distTar") { dependsOn(checkPortableRuntime) }

// Releases carry their own Java in runtime/, so users need no JDK. Linking it takes a while, so
// only release builds ask for it: gradlew :devserver:installDist -Pkodok.bundleJava=true
val bundleJava = providers.gradleProperty("kodok.bundleJava").map(String::toBoolean).getOrElse(false)

// A full JDK, not just a runtime: kodok also runs the project's own Gradle, which compiles with javac.
// Linked from the JDK running this build (the release workflow sets it up).
val jlinkRuntime by tasks.registering {
    val jdk = File(System.getProperty("java.home"))
    val output = layout.buildDirectory.dir("jlink/runtime")
    inputs.property("jdk", jdk.absolutePath)
    outputs.dir(output)
    doLast {
        val runtime = output.get().asFile
        runtime.deleteRecursively()
        val jlink = jdk.resolve("bin").listFiles { file -> file.nameWithoutExtension == "jlink" }!!.single()
        val command = listOf(
            jlink.path, "--module-path", jdk.resolve("jmods").path, "--add-modules", "ALL-MODULE-PATH",
            "--strip-debug", "--no-man-pages", "--no-header-files", "--compress=2", "--output", runtime.path,
        )
        val exitCode = ProcessBuilder(command).inheritIO().start().waitFor()
        check(exitCode == 0) { "jlink failed with exit code $exitCode" }
        // The Android Gradle plugin links java.base itself when it compiles Java sources.
        jdk.resolve("jmods/java.base.jmod").copyTo(runtime.resolve("jmods/java.base.jmod"))
    }
}

// The start scripts use the bundled Java first, then JAVA_HOME, then java on the PATH.
tasks.named<CreateStartScripts>("startScripts") {
    doLast {
        val unix = unixScript.readText()
        val unixCheck = "if [ -n \"\$JAVA_HOME\" ] ; then\n    if [ -x \"\$JAVA_HOME/jre/sh/java\" ]"
        check(unixCheck in unix) { "The Unix start script changed; update the bundled Java patch" }
        unixScript.writeText(
            unix.replaceFirst(
                unixCheck,
                "if [ -x \"\$APP_HOME/runtime/bin/java\" ] ; then\n    JAVACMD=\$APP_HOME/runtime/bin/java\nel$unixCheck",
            ),
        )
        val windows = windowsScript.readText()
        val windowsFind = checkNotNull(Regex("@rem Find java.exe\r?\n").find(windows)) {
            "The Windows start script changed; update the bundled Java patch"
        }.value
        val newline = windowsFind.removePrefix("@rem Find java.exe")
        windowsScript.writeText(
            windows.replaceFirst(
                windowsFind,
                windowsFind +
                    // UTF-8 for the QR code's blocks and `·`; consoles that refuse get plain ASCII.
                    "chcp 65001 >nul 2>&1 || set KODOK_ASCII=1$newline" +
                    "set JAVA_EXE=%APP_HOME%\\runtime\\bin\\java.exe$newline" +
                    "if exist \"%JAVA_EXE%\" goto execute$newline$newline",
            ),
        )
    }
}

// An installed dev server (gradlew :devserver:installDist) finds its compiler plugins next to `lib`.
distributions.main {
    contents {
        // The Maven folder `kodok build development` adds dev.kodok:devclient from.
        into("devclient") { from(rootProject.layout.buildDirectory.dir("devclient-repo")) }
        from(compilerPlugins) { into("plugins") }
        from(shellRuntime)
        if (bundleJava) from(jlinkRuntime) { into("runtime") }
    }
}

// `gradlew :devserver:run --args="start examples/hello"`: paths are relative to the repository root.
tasks.named<JavaExec>("run") {
    val runtimeManifest = project(":shell").layout.buildDirectory.file("kodok/debug/runtime/runtime.json")
    dependsOn(":shell:kodokDebugRuntime")
    workingDir = rootDir
    inputs.files(compilerPlugins)
    jvmArgumentProviders += CommandLineArgumentProvider {
        listOf(
            "-Dkodok.runtimeManifest=${runtimeManifest.get().asFile.absolutePath}",
            "-Dkodok.compilerPlugins=${compilerPlugins.files.joinToString(File.pathSeparator) { it.absolutePath }}",
        )
    }
}
