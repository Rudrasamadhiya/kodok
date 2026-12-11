package dev.kotlingo.shell.bundle

import android.content.res.Resources
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import java.io.File

/**
 * A loaded app's resources, added to the Resources of whatever shows the app.
 *
 * They live in their own resource package (see APP_RESOURCE_PACKAGE_ID), so the app's R ids
 * resolve next to the shell's own resources instead of replacing them. An instance is shared by
 * every screen showing the same build, and closes once that build is retired and nothing shows it.
 */
@RequiresApi(Build.VERSION_CODES.R)
class AppResources private constructor(private val provider: ResourcesProvider) {

    private val loader = ResourcesLoader().apply { addProvider(provider) }
    private var attachments = 0
    private var retired = false

    fun attach(resources: Resources) {
        resources.addLoaders(loader)
        attachments++
    }

    fun detach(resources: Resources) {
        resources.removeLoaders(loader)
        attachments--
        closeIfUnused()
    }

    /** No new screen will show this build; close as soon as the current ones let go. */
    fun retire() {
        retired = true
        closeIfUnused()
    }

    private fun closeIfUnused() {
        if (!retired || attachments > 0) return
        loader.removeProvider(provider)
        provider.close()
    }

    companion object {
        fun open(table: File): AppResources =
            // The provider duplicates the descriptor, so ours can be closed right away.
            ParcelFileDescriptor.open(table, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                AppResources(ResourcesProvider.loadFromApk(descriptor))
            }
    }
}
