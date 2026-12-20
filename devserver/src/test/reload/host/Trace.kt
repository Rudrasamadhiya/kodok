package android.os

object Trace {
    @JvmStatic fun beginSection(name: String) = Unit
    @JvmStatic fun endSection() = Unit
    @JvmStatic fun isEnabled() = false
}
