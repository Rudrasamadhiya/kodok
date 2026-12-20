package dev.kodok.devserver.discovery

import dev.kodok.devserver.project.DevClientTarget
import dev.kodok.devserver.project.EntryFunction
import dev.kodok.devserver.project.Project
import dev.kodok.devserver.project.ProjectLibraries
import dev.kodok.devserver.project.ProjectResources
import dev.kodok.devserver.project.RuntimeManifest
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText

/** A Gradle project as Kodok runs it: every module's code compiled together, libraries planned. */
/**
 * [module]: the Gradle path of the app module that runs, like `:app`. [launcher] is null for a development
 * build whose first screen Kodok can't read (Java, Views): that build starts the app's own activities.
 */
class GradleApp(val project: Project, val libraries: LibraryPlan, val launcher: LauncherEntry?, val module: String) {

    companion object {
        /**
         * The app module to run: the only one; or the one whose folder Kodok was started in; or `:app`,
         * the name Android Studio gives the main app.
         */
        private fun chooseApp(apps: List<ModuleModel>, folder: Path): ModuleModel =
            apps.singleOrNull()
                ?: apps.firstOrNull { folder.startsWith(Path(it.projectDir)) }
                ?: apps.firstOrNull { it.path == ":app" }
                ?: throw IllegalArgumentException(
                    "Several app modules (${apps.joinToString { it.path }}). Start Kodok in the folder of the one to run, " +
                        "like: kodok start ${apps.first().projectDir}",
                )

        /** The modules compile together, so layer by layer: one module's commonMain may use another's. */
        internal fun mergeLayers(modules: List<List<List<String>>>): List<List<Path>> =
            (0 until (modules.maxOfOrNull { it.size } ?: 0)).map { layer ->
                modules.flatMap { it.getOrNull(layer).orEmpty() }.distinct().map(::Path)
            }

        /** With [devClient], the code is compiled for a development build of the app instead of the Kodok app. */
        fun of(root: Path, folder: Path, allModules: List<ModuleModel>, runtime: RuntimeManifest, devClient: Boolean = false, needsLauncher: Boolean = !devClient): GradleApp {
            val app = chooseApp(allModules.filter { it.isApplication }, folder)
            // The other app modules (a catalog or sample app next to the main one) are not part of this app.
            val modules = allModules.filter { (!it.isApplication || it == app) && !(devClient && it.devClientCode) }
            val libraries = LibraryPlan.of(app, runtime)
            val sourceRoots = modules.flatMap { it.sourcePaths }.distinct()
            val launcher = if (!needsLauncher) {
                runCatching { LauncherEntry.find(Path(app.manifest!!), app.namespace, sourceRoots) }.getOrNull()
            } else LauncherEntry.find(Path(app.manifest!!), app.namespace, sourceRoots)

            // Library modules and libraries first: the app's own resources override theirs.
            val resourceRoots = libraries.resourceFolders + modules.sortedBy { it.isApplication }.flatMap { it.resourceFolders }
            val assetRoots = libraries.assetFolders + modules.sortedBy { it.isApplication }.flatMap { it.assetFolders }
            val resourcePackages = (modules.filterNot { it.isApplication }.map { it.namespace } + libraries.resourcePackages)
                .filter { it != app.namespace }.distinct()

            val project = Project(
                root = root,
                name = AppLabel.of(Path(app.manifest!!), app.resourceFolders) ?: app.projectName,
                // Not called in a development build, which starts the app's own activities.
                entry = EntryFunction(launcher?.packageName ?: app.namespace, LauncherEntry.FUNCTION_NAME, launcher?.applicationFunction),
                sourceRoots = sourceRoots,
                commonLayers = mergeLayers(modules.map { it.commonSources }),
                // A development build carries the app's resources and libraries itself.
                resources = resourceRoots.takeIf { it.isNotEmpty() && !devClient }
                    ?.let { ProjectResources(it, app.namespace, resourcePackages, assetRoots) },
                libraries = if (devClient) ProjectLibraries.NONE else ProjectLibraries(libraries.compileJars, libraries.runtimeJars, libraries.replaced, libraries.ownPackages),
                kotlinPlugins = modules.flatMap { it.kotlinPlugins }.distinct(),
                kotlinVersion = app.kotlinVersion,
                applicationId = app.applicationId,
                watchedRoots = modules.flatMap { it.editedSources + it.resourceFolders + it.assetFolders }.distinct(),
                // A development build starts the app's own activities, so it needs no launcher. It has Gradle's BuildConfig
                // in its APK, but the app's code still compiles against it here.
                generators = (if (devClient || launcher == null) emptyMap() else mapOf(LauncherEntry.FILE_NAME to launcher::generate)) +
                    BuildConfigSource.find(sourceRoots).associate { java -> BuildConfigSource.fileName(java) to { BuildConfigSource.kotlin(java.readText())!! } },
                buildTimePlugins = if (devClient) emptyList() else app.buildTimePlugins,
                devClient = if (!devClient) null else DevClientTarget(
                    // Libraries only needed at run time still matter: their classes can be supertypes of the app's.
                    compileJars = app.libraries.flatMap { it.compileJars.ifEmpty { it.jars } }.distinct().map(::Path),
                    rClassJar = Path(requireNotNull(app.rClassJar) { "Gradle did not compile the app's R class" }),
                    minSdk = app.minSdk,
                ),
            )
            return GradleApp(project, libraries, launcher, app.path)
        }
    }
}
