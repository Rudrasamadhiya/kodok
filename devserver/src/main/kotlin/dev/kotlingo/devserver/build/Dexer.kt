package dev.kotlingo.devserver.build

import com.android.tools.r8.ByteDataView
import com.android.tools.r8.CompilationFailedException
import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.DexIndexedConsumer
import com.android.tools.r8.DiagnosticsHandler
import dev.kotlingo.protocol.Diagnostic
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.streams.asSequence
import com.android.tools.r8.Diagnostic as D8Diagnostic

/**
 * Turns compiled class files into Android bytecode (DEX) with D8, in memory.
 *
 * Only the given classes are converted: libraries are passed as classpath, used for desugaring
 * decisions but never copied into the output.
 */
class Dexer {

    sealed interface Result {
        /** One DEX file per 65,536 methods, in loading order. */
        class Success(val files: List<ByteArray>) : Result
        data class Failure(val errors: List<Diagnostic>) : Result
    }

    /**
     * Converts [programs] (folders of class files, or jars), seeing the platform [library] and the
     * rest of the app as [classpath].
     */
    fun dex(programs: List<Path>, library: List<Path>, classpath: List<Path>, minApi: Int): Result {
        val classFiles = programs.flatMap { program ->
            if (!program.isDirectory()) listOf(program)
            else Files.walk(program).use { paths -> paths.asSequence().filter { it.extension == "class" }.toList() }
        }
        val output = DexCollector()
        val errors = mutableListOf<Diagnostic>()
        val handler = object : DiagnosticsHandler {
            override fun error(diagnostic: D8Diagnostic) {
                errors += Diagnostic(diagnostic.diagnosticMessage)
            }

            // D8's info notes are about bytecode in other people's jars (e.g. stripped debug info); nothing to act on.
            override fun info(diagnostic: D8Diagnostic) = Unit
        }
        try {
            D8.run(
                D8Command.builder(handler)
                    .addProgramFiles(classFiles)
                    .addLibraryFiles(library)
                    .addClasspathFiles(classpath)
                    .setMinApiLevel(minApi)
                    // Debug mode keeps line numbers and local names: stack traces point at real source lines.
                    .setMode(CompilationMode.DEBUG)
                    .setProgramConsumer(output)
                    .build(),
            )
        } catch (_: CompilationFailedException) {
            return Result.Failure(errors.ifEmpty { listOf(Diagnostic("D8 failed without a message")) })
        }

        return if (output.files.isEmpty()) Result.Failure(listOf(Diagnostic("There were no classes to convert")))
        else Result.Success(output.files.values.toList())
    }

    private class DexCollector : DexIndexedConsumer {
        val files = sortedMapOf<Int, ByteArray>()

        @Synchronized
        override fun accept(fileIndex: Int, data: ByteDataView, descriptors: Set<String>, handler: DiagnosticsHandler) {
            files[fileIndex] = data.copyByteData()
        }

        override fun finished(handler: DiagnosticsHandler) = Unit
    }
}
