package android.util

/** Stands in for the Android class in JVM tests, where the real one only throws. Keeps the messages. */
object Log {
    val messages = mutableListOf<String>()

    @JvmStatic
    fun d(tag: String?, message: String): Int {
        messages += "$tag: $message"
        return 0
    }
}
