package android.util

/** What Compose needs of Android to run on the PC, where android.jar has only empty stubs. */
object Log {
    @JvmStatic fun e(tag: String, text: String, error: Throwable?): Int { error?.printStackTrace(); return 0 }
    @JvmStatic fun e(tag: String, text: String): Int { System.err.println(text); return 0 }
    @JvmStatic fun w(tag: String, text: String): Int { System.err.println(text); return 0 }
    @JvmStatic fun d(tag: String, text: String): Int = 0
}
