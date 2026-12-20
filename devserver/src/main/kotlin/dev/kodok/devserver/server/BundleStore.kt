package dev.kodok.devserver.server

import dev.kodok.devserver.build.Bundle
import dev.kodok.devserver.build.Part

/**
 * The most recent bundles. A few older ones stay so a phone that was told about a bundle just
 * before the next build finished can still download its parts. Patches stay as long as a later one goes onto them.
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
    fun part(hash: String): Part? = bundles.values.reversed().asSequence().flatMap { it.line }.flatMap { it.parts }.firstOrNull { it.hash == hash }
}
