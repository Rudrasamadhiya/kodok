import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.android.library)
}

// Talking to the dev server: shared by the Kotlin Go app and the dev client in development builds.
android {
    namespace = "dev.kotlingo.client"
    compileSdk = libs.versions.shellCompileSdk.get().toInt()
    compileSdkMinor = libs.versions.shellCompileSdkMinor.get().toInt()
    defaultConfig {
        minSdk = libs.versions.devClientMinSdk.get().toInt()
        // Apps compiling against an older SDK can still use it: it needs no API newer than 34.
        aarMetadata { minCompileSdk = 34 }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    publishing { singleVariant("release") }
}

publishing {
    publications { create<MavenPublication>("release") { afterEvaluate { from(components["release"]) } } }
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
    api(project(":protocol"))
    api(libs.okhttp)
    api(libs.coroutines.android.floor)

    testImplementation(libs.junit)
}
