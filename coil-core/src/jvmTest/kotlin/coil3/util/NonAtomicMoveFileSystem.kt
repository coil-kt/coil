package coil3.util

import java.nio.file.AtomicMoveNotSupportedException
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.Path

/** A file system that can't move a file atomically, like a Windows MSIX app's redirected files. */
class NonAtomicMoveFileSystem(delegate: FileSystem) : ForwardingFileSystem(delegate) {
    override fun atomicMove(source: Path, target: Path) {
        throw AtomicMoveNotSupportedException(source.toString(), target.toString(), "unsupported")
    }
}
