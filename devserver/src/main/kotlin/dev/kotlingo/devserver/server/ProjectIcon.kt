package dev.kotlingo.devserver.server

import dev.kotlingo.devserver.project.Project
import io.ktor.http.ContentType
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readBytes

/**
 * The project's launcher icon, for the Kotlin Go app's project list: the sharpest PNG or WebP
 * `ic_launcher` in its resources. Icons drawn only as vectors are not shown.
 */
internal class ProjectIcon(val bytes: ByteArray, val type: ContentType) {
    companion object {
        private val DENSITIES = listOf("xxxhdpi", "xxhdpi", "xhdpi", "hdpi", "mdpi")
        private val NAMES = listOf("ic_launcher", "ic_launcher_round")
        private val TYPES = mapOf("png" to ContentType.Image.PNG, "webp" to ContentType("image", "webp"))

        fun find(project: Project): ProjectIcon? {
            // Later resource folders override earlier ones, like the app's own build.
            val roots = project.resources?.roots.orEmpty().asReversed()
            for (density in DENSITIES) for (root in roots) for (kind in listOf("mipmap", "drawable")) {
                val folder = root.resolve("$kind-$density")
                if (!folder.isDirectory()) continue
                val icon = folder.listDirectoryEntries()
                    .filter { it.nameWithoutExtension in NAMES && it.extension in TYPES }
                    .minByOrNull { NAMES.indexOf(it.nameWithoutExtension) }
                    ?: continue
                return ProjectIcon(icon.readBytes(), TYPES.getValue(icon.extension))
            }
            return null
        }
    }
}
