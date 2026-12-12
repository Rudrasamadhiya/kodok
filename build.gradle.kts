plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// The dev client and what it needs are published to a Maven folder that ships with the dev server:
// `kotlingo build development` adds dev.kotlingo:devclient from it to an app's debug build.
val devClientModules = setOf("protocol", "client", "devclient")
subprojects {
    group = "dev.kotlingo"
    version = rootProject.libs.versions.kotlingo.get()
    if (name in devClientModules) {
        apply(plugin = "maven-publish")
        extensions.configure<PublishingExtension> {
            repositories { maven { name = "devClient"; url = uri(rootProject.layout.buildDirectory.dir("devclient-repo")) } }
        }
    }
}
