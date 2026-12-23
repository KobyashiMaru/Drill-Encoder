package android.media

import java.nio.ByteBuffer

/** Stands in for the Android class in JVM tests, where nobody can create the real one. */
abstract class Image : AutoCloseable {
    abstract fun getWidth(): Int
    abstract fun getHeight(): Int
    abstract fun getPlanes(): Array<Plane>
    abstract fun getTimestamp(): Long

    abstract class Plane {
        abstract fun getBuffer(): ByteBuffer
        abstract fun getRowStride(): Int
    }
}
