import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

// Added to an app's debug build by `kotlingo build development`. Plain Android views, so it works
// with whatever versions of Compose and AndroidX the app uses.
android {
    namespace = "dev.kotlingo.devclient"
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
    api(project(":client"))
}
