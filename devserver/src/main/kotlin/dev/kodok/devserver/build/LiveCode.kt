package dev.kodok.devserver.build

import dev.kodok.reload.Engine
import dev.kodok.reload.Library
import dev.kodok.reload.Outcome
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes

/**
 * The app's own code for phones that take an edit into the running app: the whole app once, with a check at the
 * start of each method, and from then on patches. Whatever can't be patched is sent as the whole app again.
 */
internal class LiveCode(private val dexer: Dexer, private val appDexer: AppDexer, private val folder: Path) {

    /** What the code is built against; [setup] changes with any of it. */
    class Surroundings(val rClasses: List<Path>, val platform: List<Path>, val libraries: List<Path>, val minSdk: Int, val setup: String)

    sealed interface Result {
        class Whole(val dex: Dexer.Result) : Result
        /** [entry]'s `apply()` puts it into an app that has every patch before it. */
        class Patch(val dex: List<ByteArray>, val entry: String, val notes: List<String>) : Result
        /** No patch can do this edit. [reason] is null when nothing changed. */
        class NoPatch(val reason: String?) : Result
    }

    private var engine: Engine? = null
    private var library: Pair<String, Library>? = null
    /** What the running app was sent so far, newest first: D8 looks classes up here. */
    private var sent = emptyList<Path>()

    /** The whole app, as [classes] holds it. Patches go onto this one from now on. */
    fun whole(classes: Path, around: Surroundings): Result.Whole {
        engine = null
        val start = try {
            val known = library?.takeIf { it.first == around.setup }?.second
                ?: Library(around.rClasses + around.libraries + around.platform).also { library = around.setup to it }
            val fresh = Engine(known, read(classes))
            write(fresh.start, "start").also { engine = fresh }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            // Never the reason an app can't run: as compiled, it only can't take patches.
            classes
        }
        sent = listOf(start)
        val marker = if (engine == null) "" else "|live"
        return Result.Whole(appDexer.dex(listOf(start) + around.rClasses, around.platform, around.libraries, around.minSdk, "${around.setup}|${around.minSdk}$marker"))
    }

    /** What turns the app sent last into [classes]. */
    fun patch(classes: Path, around: Surroundings): Result {
        val engine = engine ?: return Result.NoPatch("this app's code can't be patched")
        return try {
            when (val outcome = engine.update(read(classes))) {
                Outcome.Nothing -> Result.NoPatch(null)
                is Outcome.Refused -> Result.NoPatch(outcome.reason)
                is Outcome.Patch -> {
                    val name = outcome.entry.substringAfterLast('/')
                    val out = write(outcome.classes, name)
                    when (val dex = dexer.dex(listOf(out), around.platform, sent + around.rClasses + around.libraries, around.minSdk)) {
                        is Dexer.Result.Failure -> Result.NoPatch("the patch can't be converted: ${dex.errors.first().message}")
                        is Dexer.Result.Success -> {
                            sent = listOf(out) + sent
                            Result.Patch(dex.files, outcome.entry.replace('/', '.'), outcome.notes)
                        }
                    }
                }
            }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            Result.NoPatch("the patch failed: $e")
        }
    }

    private fun read(classes: Path): Map<String, ByteArray> = Files.walk(classes).use { paths -> paths.filter { it.extension == "class" }.toList() }
        .associate { classes.relativize(it).invariantSeparatorsPathString.removeSuffix(".class") to it.readBytes() }

    @OptIn(ExperimentalPathApi::class)
    private fun write(classes: Map<String, ByteArray>, name: String): Path {
        // A new whole app: the patches of the one before are of no use.
        if (name == "start") folder.deleteRecursively()
        val out = folder.resolve(name)
        for ((type, bytes) in classes) out.resolve("$type.class").also { it.parent.createDirectories() }.writeBytes(bytes)
        return out
    }
}
