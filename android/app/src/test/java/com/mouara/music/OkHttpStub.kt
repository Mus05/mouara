@file:Suppress("PackageDirectoryMismatch", "unused")

package android.net.ssl

/** Test only. OkHttp mentions this Android 37 class; phones resolve it lazily, the PC's JVM insists on finding it. */
class InvalidEchDataException(m: String) : java.io.IOException(m)
