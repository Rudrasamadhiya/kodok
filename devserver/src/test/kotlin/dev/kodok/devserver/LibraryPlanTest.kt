package dev.kodok.devserver

import dev.kodok.devserver.discovery.LibraryPlan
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
