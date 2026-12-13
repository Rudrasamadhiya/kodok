package dev.kotlingo.devserver

import dev.kotlingo.devserver.discovery.GradleSteps
import dev.kotlingo.devserver.discovery.GradleSteps.Step
import dev.kotlingo.devserver.doctor.Doctor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerminalStepsTest {

    @Test
    fun `reads the build step from Android task names`() {
        mapOf(
            "preBuild" to Step.Resources,
            "processDebugResources" to Step.Resources,
            "compileDebugNavigationResources" to Step.Resources,
            "compileDebugAidl" to Step.Resources,
            "desugarDebugFileDependencies" to Step.Resources,
            "kaptGenerateStubsDebugKotlin" to Step.Compile,
            "compileDebugKotlin" to Step.Compile,
            "compileDebugJavaWithJavac" to Step.Compile,
            "hiltJavaCompileDebug" to Step.Compile,
            "transformDebugClassesWithAsm" to Step.Compile,
            "dexBuilderDebug" to Step.Dex,
            "mergeExtDexDebug" to Step.Resources,
            "mergeProjectDexDebug" to Step.Dex,
            "minifyReleaseWithR8" to Step.Dex,
            "signingConfigWriterRelease" to Step.Resources,
            "processReleaseManifestForPackage" to Step.Resources,
            "bundleReleaseResources" to Step.Resources,
            "packageReleaseResources" to Step.Resources,
            "packageDebug" to Step.Package,
            "packageReleaseBundle" to Step.Package,
            "signReleaseBundle" to Step.Package,
            "bundleRelease" to Step.Package,
            "assembleDebug" to Step.Package,
            "kotlingoBuild" to Step.Package,
        ).forEach { (task, step) -> assertEquals(step, GradleSteps.stepOf(task), task) }
    }

    @Test
    fun `says long steps in minutes`() {
        assertEquals("48 s", GradleSteps.minutes(48))
        assertEquals("5 min 49 s", GradleSteps.minutes(349))
    }

    @Test
    fun `compares versions by their numbers`() {
        assertTrue(Doctor.newer("0.2.10", "0.2.9"))
        assertTrue(Doctor.newer("0.2.1", "0.2.0"))
        assertFalse(Doctor.newer("0.2.1", "0.2.1"))
        assertFalse(Doctor.newer("2.1", "2.3.21"))
    }
}
