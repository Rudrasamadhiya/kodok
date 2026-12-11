package dev.kotlingo.devserver.server

import dev.kotlingo.devserver.build.Bundle
import dev.kotlingo.devserver.build.Part

/**
 * The most recent bundles. A few older ones stay so a phone that was told about a bundle just
 * before the next build finished can still download its parts.
 */
class BundleStore(private val capacity: Int = 4) {
    private val bundles = object : LinkedHashMap<String, Bundle>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bundle>) = size > capacity
    }

    @Synchronized
    fun put(bundle: Bundle) {
        bundles.remove(bundle.id) // re-insert so an unchanged rebuild counts as newest
        bundles[bundle.id] = bundle
    }

    /** A part of any kept bundle; unchanged parts are shared between bundles. */
    @Synchronized
    fun part(hash: String): Part? = bundles.values.firstNotNullOfOrNull { bundle -> bundle.parts.firstOrNull { it.hash == hash } }
}
