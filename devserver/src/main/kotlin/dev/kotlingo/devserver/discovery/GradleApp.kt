package dev.kotlingo.devserver.discovery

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
        fun of(root: Path, modules: List<ModuleModel>, runtime: RuntimeManifest): GradleApp {
            val app = modules.single { it.isApplication }
            val libraries = LibraryPlan.of(app, runtime)
            val sourceRoots = modules.flatMap { it.sourcePaths }.distinct()
            val launcher = LauncherEntry.find(Path(app.manifest!!), app.namespace, sourceRoots)

            // Library modules and libraries first: the app's own resources override theirs.
            val resourceRoots = libraries.resourceFolders + modules.sortedBy { it.isApplication }.flatMap { it.resourceFolders }
            val resourcePackages = (modules.filterNot { it.isApplication }.map { it.namespace } + libraries.resourcePackages)
                .filter { it != app.namespace }.distinct()

            val project = Project(
                root = root,
                name = app.projectName,
                entry = EntryFunction(launcher.packageName, LauncherEntry.FUNCTION_NAME),
                sourceRoots = sourceRoots,
                resources = resourceRoots.takeIf { it.isNotEmpty() }?.let { ProjectResources(it, app.namespace, resourcePackages) },
                libraries = ProjectLibraries(libraries.compileJars, libraries.runtimeJars),
                kotlinPlugins = modules.flatMap { it.kotlinPlugins }.distinct(),
                watchedRoots = modules.flatMap { it.editedSources + it.resourceFolders }.distinct(),
                generators = mapOf(LauncherEntry.FILE_NAME to launcher::generate),
            )
            return GradleApp(project, libraries, launcher)
        }
    }
}
