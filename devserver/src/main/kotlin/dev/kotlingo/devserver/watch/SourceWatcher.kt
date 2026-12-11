package dev.kotlingo.devserver.watch

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.WatchKey
import java.nio.file.WatchService
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.isDirectory
import kotlin.streams.asSequence

/**
 * Emits the files under [roots] that [isInput] accepts whenever some are created, changed or deleted.
 * Folders created later are watched too, unless [skipFolder] rejects them. One emission may stand for
 * several file events.
 */
class SourceWatcher(
    private val roots: List<Path>,
    private val isInput: (Path) -> Boolean,
    private val skipFolder: (Path) -> Boolean = { false },
) {

    fun changes(): Flow<Set<Path>> = channelFlow {
        val service = FileSystems.getDefault().newWatchService()
        val folders = mutableMapOf<WatchKey, Path>()
        roots.forEach { service.registerTree(it, folders) }

        launch(Dispatchers.IO) {
            try {
                while (true) {
                    val key = service.take()
                    val folder = folders[key] ?: continue
                    val changed = mutableSetOf<Path>()
                    for (event in key.pollEvents()) {
                        val path = folder.resolve(event.context() as? Path ?: continue)
                        if (event.kind() == ENTRY_CREATE && path.isDirectory() && !skipFolder(path)) {
                            service.registerTree(path, folders)
                            // A folder can arrive with files already in it.
                            Files.walk(path).use { paths -> paths.asSequence().filter(isInput).forEach { changed.add(it) } }
                        }
                        if (isInput(path)) changed.add(path)
                    }
                    if (!key.reset()) folders.remove(key)
                    if (changed.isNotEmpty()) send(changed)
                }
            } catch (_: ClosedWatchServiceException) {
                // awaitClose below closed the service: the collector is gone.
            }
        }
        awaitClose { service.close() }
    }

    private fun WatchService.registerTree(root: Path, folders: MutableMap<WatchKey, Path>) {
        Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (dir != root && skipFolder(dir)) return FileVisitResult.SKIP_SUBTREE
                folders[dir.register(this@registerTree, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE)] = dir
                return FileVisitResult.CONTINUE
            }
        })
    }
}
