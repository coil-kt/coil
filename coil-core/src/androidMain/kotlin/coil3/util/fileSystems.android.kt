package coil3.util

import android.os.StatFs
import okio.FileSystem
import okio.IOException
import okio.Path

internal actual fun FileSystem.remainingFreeSpaceBytes(directory: Path): Long {
    val stats = StatFs(directory.toFile().apply { mkdir() }.absolutePath)
    return stats.availableBytes
}

// `java.nio.file` needs API 26. An app's own directories are on one volume, so an atomic move works.
internal actual fun IOException.isAtomicMoveNotSupported(): Boolean = false
