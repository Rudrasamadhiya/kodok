import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    `java-library`
}

// Runs on the PC (dev server) and on the phone (shell), so it stays plain JVM code.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
// Published for apps to build against (dev builds): Kotlin metadata at 2.2 can be read by apps on Kotlin
// 2.1 and newer, where 2.5 would demand 2.4 or newer; the stdlib it asks for is 2.2 for the same reason
// (and the libraries it asks for are the *ForApps versions in libs.versions.toml).
kotlin {
    coreLibrariesVersion = "2.2.21"
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        languageVersion.set(KotlinVersion.KOTLIN_2_2)
        apiVersion.set(KotlinVersion.KOTLIN_2_2)
    }
}

dependencies {
    api(libs.serialization.json.floor)
    testImplementation(kotlin("test"))
}

tasks.test { useJUnitPlatform() }

java { withSourcesJar() }
publishing { publications { create<MavenPublication>("release") { from(components["java"]) } } }
