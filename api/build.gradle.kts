import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.kotlingo.api"
    compileSdk = libs.versions.shellCompileSdk.get().toInt()
    compileSdkMinor = libs.versions.shellCompileSdkMinor.get().toInt()
    defaultConfig { minSdk = libs.versions.shellMinSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.runtime)
}
