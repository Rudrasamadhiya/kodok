package dev.kotlingo.devserver.discovery

import dev.kotlingo.devserver.project.DevClientTarget
import dev.kotlingo.devserver.project.EntryFunction
import dev.kotlingo.devserver.project.Project
import dev.kotlingo.devserver.project.ProjectLibraries
import dev.kotlingo.devserver.project.ProjectResources
import dev.kotlingo.devserver.project.RuntimeManifest
import java.nio.file.Path
import kotlin.io.path.Path

/** A Gradle project as Kotlin Go runs it: every module's code compiled together, libraries planned. */
class GradleApp(val project: Project, val libraries: LibraryPlan, val launcher: LauncherEntry) {

    companion object {
        /** With [devClient], the code is compiled for a development build of the app instead of the Kotlin Go app. */
        fun of(root: Path, allModules: List<ModuleModel>, runtime: RuntimeManifest, devClient: Boolean = false): GradleApp {
            val modules = if (devClient) allModules.filterNot { it.devClientCode } else allModules
            val app = modules.single { it.isApplication }
            val libraries = LibraryPlan.of(app, runtime)
            val sourceRoots = modules.flatMap { it.sourcePaths }.distinct()
            val launcher = LauncherEntry.find(Path(app.manifest!!), app.namespace, sourceRoots)

            // Library modules and libraries first: the app's own resources override theirs.
            val resourceRoots = libraries.resourceFolders + modules.sortedBy { it.isApplication }.flatMap { it.resourceFolders }
            val assetRoots = libraries.assetFolders + modules.sortedBy { it.isApplication }.flatMap { it.assetFolders }
            val resourcePackages = (modules.filterNot { it.isApplication }.map { it.namespace } + libraries.resourcePackages)
                .filter { it != app.namespace }.distinct()

            val project = Project(
                root = root,
                name = app.projectName,
                entry = EntryFunction(launcher.packageName, LauncherEntry.FUNCTION_NAME),
                sourceRoots = sourceRoots,
                // A development build carries the app's resources and libraries itself.
                resources = resourceRoots.takeIf { it.isNotEmpty() && !devClient }
                    ?.let { ProjectResources(it, app.namespace, resourcePackages, assetRoots) },
                libraries = if (devClient) ProjectLibraries.NONE else ProjectLibraries(libraries.compileJars, libraries.runtimeJars),
                kotlinPlugins = modules.flatMap { it.kotlinPlugins }.distinct(),
                watchedRoots = modules.flatMap { it.editedSources + it.resourceFolders + it.assetFolders }.distinct(),
                generators = mapOf(LauncherEntry.FILE_NAME to launcher::generate),
                devClient = if (!devClient) null else DevClientTarget(
                    // Libraries only needed at run time still matter: their classes can be supertypes of the app's.
                    compileJars = app.libraries.flatMap { it.compileJars.ifEmpty { it.jars } }.distinct().map(::Path),
                    rClassJar = Path(requireNotNull(app.rClassJar) { "Gradle did not compile the app's R class" }),
                    minSdk = app.minSdk,
                ),
            )
            return GradleApp(project, libraries, launcher)
        }
    }
}
