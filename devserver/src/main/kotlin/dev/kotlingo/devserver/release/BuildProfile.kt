package dev.kotlingo.devserver.release

/** What `kotlingo build` makes, named like EAS build profiles. */
enum class BuildProfile(val id: String, val extension: String, val description: String) {
    Development("development", "apk", "your app with Kotlin Go's dev client: it runs the code kotlingo start --dev-client serves"),
    Preview("preview", "apk", "the release APK, to install on any phone and share before publishing"),
    Production("production", "aab", "the release App Bundle to upload to Google Play"),
    ;

    companion object {
        fun of(name: String): BuildProfile? = entries.firstOrNull { it.id.equals(name, ignoreCase = true) }
    }
}
