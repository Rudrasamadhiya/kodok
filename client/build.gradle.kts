import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

// Talking to the dev server: shared by the Kotlin Go app and the dev client in development builds.
android {
    namespace = "dev.kotlingo.client"
    compileSdk = libs.versions.shellCompileSdk.get().toInt()
    compileSdkMinor = libs.versions.shellCompileSdkMinor.get().toInt()
    defaultConfig { minSdk = libs.versions.devClientMinSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    publishing { singleVariant("release") }
}

publishing {
    publications { create<MavenPublication>("release") { afterEvaluate { from(components["release"]) } } }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    api(project(":protocol"))
    api(libs.okhttp)
    api(libs.coroutines.android)

    testImplementation(libs.junit)
}
