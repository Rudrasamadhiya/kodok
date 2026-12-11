pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "kotlin-go"

include(
    ":protocol",  // messages shared by the dev server and the shell app
    ":api",       // the contract loaded app code is compiled against
    ":shell",     // the phone app: connects, downloads, loads and shows your app
    ":devserver", // the PC side: watches, compiles, dexes and serves your app
)
