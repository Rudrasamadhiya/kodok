package dev.kotlingo.devserver

import dev.kotlingo.devserver.discovery.LibraryPlan
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryPlanTest {

    @Test
    fun oneNameForALibraryBeforeAndAfterItWentMultiplatform() {
        assertEquals(
            LibraryPlan.sameLibrary("androidx.navigation:navigation-common-android"),
            LibraryPlan.sameLibrary("androidx.navigation:navigation-common"),
        )
        assertEquals(
            LibraryPlan.sameLibrary("androidx.collection:collection-jvm"),
            LibraryPlan.sameLibrary("androidx.collection:collection"),
        )
    }
}
