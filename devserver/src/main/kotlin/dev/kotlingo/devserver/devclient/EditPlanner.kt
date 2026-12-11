package dev.kotlingo.devserver.devclient

import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.walk

/**
 * Decides, for each batch of saved files, whether Kotlin Go can patch the running app or Gradle has
 * to build and install it again. When in doubt, Gradle: a slower update is better than a wrong one.
 */
class EditPlanner(private val modules: List<ModuleModel>, private val projectRoot: Path) {

    sealed interface Plan {
        /** Nothing the app is built from changed. */
        data object Nothing : Plan

        /** Kotlin files to compile on top of the installed APK. */
        data class Patch(val files: Map<ModuleModel, Set<Path>>) : Plan

        data class Reinstall(val reason: String) : Plan
    }

    /**
     * Source and resource files the app is built from: the ones Gradle built it from, and Kotlin files
     * added since. Deleting anything else (an editor's or a tool's temporary file) changes nothing.
     */
    private val appFiles = mutableSetOf<Path>()

    /** Annotations of each file Gradle compiled, in modules where annotation processors read them. */
    private val processedAnnotations = mutableMapOf<Path, Set<String>>()

    init {
        // Made right after a Gradle build: the installed APK matches the files as they are now.
        modules.forEach { module ->
            (module.editedSources + module.resourceFolders).filter { it.exists() }.forEach { root ->
                root.walk().forEach { file ->
                    appFiles.add(file)
                    if (module.kotlin?.annotationProcessing == true && file.extension == "kt") processedAnnotations[file] = annotations(file)
                }
            }
        }
    }

    /** Whether a change to [path] can matter to the app. Editors' temporary files never do. */
    fun isInput(path: Path): Boolean =
        TEMPORARY_FILE.none { path.name.matches(it) } && (moduleOf(path) != null || isBuildFile(path))

    /** Folders with nothing the developer edits: build output, IDE and VCS state. */
    fun isSkipped(folder: Path): Boolean = isSkippedName(folder) || modules.any { folder == it.buildPath }

    fun plan(changed: Set<Path>): Plan {
        val kotlin = mutableMapOf<ModuleModel, MutableSet<Path>>()
        for (path in changed) {
            if (isBuildFile(path)) return Plan.Reinstall("${relative(path)} changed")
            val module = moduleOf(path) ?: continue
            if (!path.exists()) {
                // Gone classes may still be referenced by code that is not recompiled.
                if (appFiles.any { it.startsWith(path) }) return Plan.Reinstall("${relative(path)} was deleted")
                continue
            }
            if (!path.isRegularFile()) continue // a new folder: its files are reported with it
            if (path.extension != "kt" || module.editedSources.none(path::startsWith)) {
                return Plan.Reinstall("${relative(path)} is not Kotlin code")
            }
            val settings = module.kotlin ?: return Plan.Reinstall("${module.path} has no Kotlin setup")
            if (settings.annotationProcessing) {
                val used = (annotations(path) + processedAnnotations[path].orEmpty()) - UNPROCESSED_ANNOTATIONS
                if (used.isNotEmpty()) return Plan.Reinstall("${relative(path)} uses @${used.sorted().joinToString(", @")}, read by annotation processors")
            }
            kotlin.getOrPut(module) { mutableSetOf() }.add(path)
            appFiles.add(path)
        }
        return if (kotlin.isEmpty()) Plan.Nothing else Plan.Patch(kotlin)
    }

    private fun moduleOf(path: Path): ModuleModel? = modules.firstOrNull { module ->
        (module.editedSources + module.resourceFolders).any(path::startsWith) ||
            (path.startsWith(module.projectDir) && path.name == "AndroidManifest.xml")
    }

    private fun isBuildFile(path: Path): Boolean = BUILD_FILE.any { path.name.matches(it) }

    private fun relative(path: Path): String = projectRoot.relativize(path).toString()

    companion object {
        /** Folders skipped by name alone, before Gradle has said where the build folders are. */
        fun isSkippedName(folder: Path): Boolean = folder.name in SKIPPED_FOLDERS

        private val SKIPPED_FOLDERS = setOf("build", ".gradle", ".git", ".idea", ".kotlin", ".kotlingo", "node_modules")
        private val BUILD_FILE = listOf(Regex(""".+\.gradle(\.kts)?"""), Regex(""".+\.versions\.toml"""), Regex("""gradle\.properties"""))
        private val TEMPORARY_FILE = listOf(Regex(""".*~"""), Regex(""".+\.(tmp|swp|bak)"""), Regex(""".+___jb_(tmp|old)___"""), Regex("""\.#.*"""))
        private val ANNOTATION = Regex("""@([A-Z][A-Za-z0-9_]*)""")

        /** Annotations no annotation processor in common use reads: editing their files is safe to patch. */
        private val UNPROCESSED_ANNOTATIONS = setOf(
            "Composable", "ReadOnlyComposable", "NonRestartableComposable", "Stable", "Immutable", "Preview",
            "PreviewLightDark", "PreviewScreenSizes", "PreviewFontScale", "PreviewParameter", "OptIn", "Suppress",
            "SuppressLint", "Deprecated", "JvmStatic", "JvmOverloads", "JvmName", "JvmField", "JvmInline", "Volatile",
            "Throws", "RequiresApi", "ChecksSdkIntAtLeast", "VisibleForTesting", "DrawableRes", "StringRes", "ColorRes",
            "DimenRes", "PluralsRes", "IdRes", "ColorInt", "FloatRange", "IntRange", "Serializable", "SerialName",
            "Transient", "Parcelize", "IgnoredOnParcel", "ExperimentalMaterial3Api", "ExperimentalFoundationApi",
            "ExperimentalCoroutinesApi", "FlowPreview", "Keep", "CallSuper", "UiThread", "MainThread", "WorkerThread",
        )

        private fun annotations(file: Path): Set<String> =
            if (!file.exists()) emptySet() else ANNOTATION.findAll(file.readText()).map { it.groupValues[1] }.toSet()
    }
}
