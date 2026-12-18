package coil3.util

import okio.FileSystem
import okio.IOException
import okio.Path

internal actual fun FileSystem.remainingFreeSpaceBytes(directory: Path): Long {
    // TODO: Figure out how to compute remaining free space.
    return 4L * 1024 * 1024 * 1024 // 4 GB
}

internal actual fun IOException.isAtomicMoveNotSupported(): Boolean = false
