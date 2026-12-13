package dev.kotlingo.devserver.discovery

import dev.kotlingo.devserver.Console
import kotlin.time.TimeSource

/**
 * A Gradle app build as five steps the terminal can show, read from the names of the tasks Gradle
 * runs: one live line ("⠹ Compile  ▰▰▰▱▱  :app:compileDebugKotlin  72 s") and one line per finished
 * step, instead of the hundreds of task names Gradle prints.
 */
internal class GradleSteps {

    enum class Step(val label: String) { Prepare("Prepare"), Resources("Resources"), Compile("Compile"), Dex("Dex"), Package("Package") }

    var current = Step.Prepare
        private set

    private var since = TimeSource.Monotonic.markNow()
    private var task = "configuring the project"

    init {
        show()
    }

    /** A `> Task :app:compileDebugKotlin` line from Gradle's plain console. */
    fun task(line: String) {
        task = line.removePrefix("> Task ").substringBefore(' ')
        val step = stepOf(task.substringAfterLast(':'))
        // Gradle runs some tasks of earlier steps late (lint models, metadata): the steps only go forward.
        if (step > current) {
            Console.progress(null) // so the live line's clock counts the next step from zero
            Console.success("${current.label} · ${minutes(since.elapsedNow().inWholeSeconds)}")
            current = step
            since = TimeSource.Monotonic.markNow()
        }
        show()
    }

    /** Ends the live line; the last step is said done when the build succeeded. */
    fun finish(succeeded: Boolean) {
        Console.progress(null)
        if (succeeded) Console.success("${current.label} · ${minutes(since.elapsedNow().inWholeSeconds)}")
    }

    private fun show() {
        val done = current.ordinal
        val bar = "▰".repeat(done + 1) + "▱".repeat(Step.entries.size - done - 1)
        Console.progress("${current.label.padEnd(LABEL_WIDTH)} $bar  ${task.take(TASK_WIDTH)}")
    }

    companion object {
        private val LABEL_WIDTH = Step.entries.maxOf { it.label.length }
        private const val TASK_WIDTH = 44

        /** The tasks that write the APK or bundle, not the many that only prepare for it (signingConfigWriter…). */
        private val PACKAGE = Regex("""(package|assemble|bundle)[a-z]*|sign[a-z]*bundle|kotlingobuild""")
        private val PREPARING = listOf("resources", "manifest", "assets", "jni", "renderscript", "shaders")

        /** Which step a task belongs to, by the words Android's Gradle plugin uses in task names. */
        internal fun stepOf(name: String): Step {
            val task = name.lowercase()
            return when {
                PACKAGE.matches(task) && PREPARING.none(task::contains) -> Step.Package
                // Only the app's own code: the libraries are dexed (mergeExtDex) while it still compiles.
                listOf("dexbuilder", "mergedex", "mergeprojectdex", "minify", "l8dex").any(task::startsWith) -> Step.Dex
                listOf("compile", "kapt", "ksp", "hiltjavacompile", "transform").any(task::startsWith) &&
                    !task.contains("resources") && !task.contains("aidl") && !task.contains("shaders") -> Step.Compile
                else -> Step.Resources
            }
        }

        /** "48 s", "2 min 5 s". */
        internal fun minutes(seconds: Long): String =
            if (seconds < 60) "$seconds s" else "${seconds / 60} min ${seconds % 60} s"
    }
}
