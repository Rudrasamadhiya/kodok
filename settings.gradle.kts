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
    ":client",    // talking to the dev server, shared by the shell and the dev client
    ":shell",     // the phone app: connects, downloads, loads and shows your app
    ":devclient", // added to development builds: loads code from the dev server into the app itself
    ":devserver", // the PC side: watches, compiles, dexes and serves your app
)
