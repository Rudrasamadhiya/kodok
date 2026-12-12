package dev.kotlingo.shell.bundle

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import java.io.File

/**
 * A loaded app's resources and assets, next to the shell's own.
 *
 * They live in their own resource package (see APP_RESOURCE_PACKAGE_ID), so the app's R ids
 * resolve beside the shell's instead of replacing them. One instance serves every screen showing
 * the same build, and is released once that build is retired and nothing shows it.
 */
sealed class AppResources {

    /** No new screen will show this build; release it as soon as the current ones let go. */
    abstract fun retire()

    /**
     * Android 11 and newer: a loader added to existing Resources, the activity's and the
     * application's, so code holding either context finds the app's resources and assets.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    class Loaded internal constructor(private val provider: ResourcesProvider) : AppResources() {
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

        override fun retire() {
            retired = true
            closeIfUnused()
        }

        private fun closeIfUnused() {
            if (!retired || attachments > 0) return
            loader.removeProvider(provider)
            provider.close()
        }
    }

    /**
     * Android 8.1 to 10, which cannot add resources to existing Resources: new Resources made from
     * the shell's APK with the build's table as a split, shown by the activity in place of its own.
     * Code holding the application context still sees only the shell's.
     */
    class Combined internal constructor(val resources: Resources) : AppResources() {
        // Android's resources cache drops them once nothing holds them.
        override fun retire() = Unit
    }

    companion object {
        fun open(context: Context, table: File): AppResources =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // The provider duplicates the descriptor, so ours can be closed right away.
                ParcelFileDescriptor.open(table, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    Loaded(ResourcesProvider.loadFromApk(descriptor))
                }
            } else {
                val shell = context.applicationInfo
                val withTable = ApplicationInfo(shell).apply {
                    splitSourceDirs = (shell.splitSourceDirs ?: emptyArray<String>()) + table.path
                    splitPublicSourceDirs = (shell.splitPublicSourceDirs ?: emptyArray<String>()) + table.path
                }
                Combined(context.packageManager.getResourcesForApplication(withTable))
            }
    }
}
