package coil3.util

import java.nio.file.AtomicMoveNotSupportedException
import okio.FileSystem
import okio.IOException
import okio.Path

internal actual fun FileSystem.remainingFreeSpaceBytes(directory: Path): Long {
    return directory.toFile().freeSpace
}

internal actual fun IOException.isAtomicMoveNotSupported(): Boolean {
    return this is AtomicMoveNotSupportedException
}
