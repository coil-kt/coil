/*
 * Copyright (C) 2011 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package coil3.util

import kotlin.random.Random
import kotlin.random.nextULong
import okio.FileNotFoundException
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import okio.use

internal expect fun defaultFileSystem(): FileSystem

internal expect fun FileSystem.remainingFreeSpaceBytes(directory: Path): Long

/** Return true if this exception means that the file system can't move a file atomically. */
internal expect fun IOException.isAtomicMoveNotSupported(): Boolean

/**
 * Move [source] to [target], replacing [target] if it exists.
 *
 * Use an atomic move if the file system supports it. Else copy [source] to [target] and delete
 * [source]. For example, Windows can redirect the files of an MSIX app to another volume, where
 * an atomic move is not possible.
 *
 * The copy takes time in proportion to the file size, and [coil3.disk.DiskLruCache] holds its
 * lock while it commits an edit. This is acceptable because only such file systems copy.
 *
 * Only [isAtomicMoveNotSupported] errors fall back to a copy. On the JVM, Okio also turns an
 * [UnsupportedOperationException] from `Files.move` into a plain [IOException] with the message
 * "atomic move not supported". That error is not matched, because its message is not a stable
 * API, so a file system provider that throws it still fails here.
 */
internal fun FileSystem.moveFile(source: Path, target: Path) {
    try {
        atomicMove(source, target)
        return
    } catch (e: IOException) {
        if (!e.isAtomicMoveNotSupported()) throw e
    }

    source(source).use { input ->
        // If the target can't be opened, it is not changed.
        val output = sink(target)
        try {
            output.buffer().use { it.writeAll(input) }
        } catch (e: IOException) {
            // The target is truncated or partially written. Delete it so that it isn't read as valid.
            try {
                delete(target)
            } catch (deleteError: IOException) {
                e.addSuppressed(deleteError)
            }
            throw e
        }
    }
    delete(source)
}

/** Create a new empty file. */
internal fun FileSystem.createFile(file: Path, mustCreate: Boolean = false) {
    if (mustCreate) {
        sink(file, mustCreate = true).closeQuietly()
    } else if (!exists(file)) {
        sink(file).closeQuietly()
    }
}

/** https://github.com/square/okio/issues/1090 */
internal fun FileSystem.createTempFile(): Path {
    var tempFile: Path
    do {
        tempFile = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "tmp_${Random.nextULong()}"
    } while (exists(tempFile))
    createFile(tempFile, mustCreate = true)
    return tempFile
}

/** Tolerant delete, try to clear as many files as possible even after a failure. */
internal fun FileSystem.deleteContents(directory: Path) {
    var exception: IOException? = null
    val files = try {
        list(directory)
    } catch (_: FileNotFoundException) {
        return
    }
    for (file in files) {
        try {
            if (metadata(file).isDirectory) {
                deleteContents(file)
            }
            delete(file)
        } catch (e: IOException) {
            if (exception == null) {
                exception = e
            }
        }
    }
    if (exception != null) {
        throw exception
    }
}

/**
 * Returns the extension of this file (not including the dot), or an empty string
 * if it doesn't have one.
 */
internal val Path.extension: String
    get() = name.substringAfterLast('.', "")
