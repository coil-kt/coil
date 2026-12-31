package coil3.disk

import coil3.util.NonAtomicMoveFileSystem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import okio.Buffer
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.ForwardingSink
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.Sink
import okio.buffer
import okio.fakefilesystem.FakeFileSystem
import okio.use

/**
 * Some file systems can't move a file atomically, even inside one directory. For example, Windows
 * redirects the files of an MSIX app to another volume and [java.nio.file.Files.move] then throws
 * [java.nio.file.AtomicMoveNotSupportedException].
 */
class NonAtomicMoveDiskLruCacheTest {

    private lateinit var delegate: FakeFileSystem
    private lateinit var faultyFileSystem: CopyFaultFileSystem
    private lateinit var fileSystem: NonAtomicMoveFileSystem
    private val dispatcher = SimpleTestDispatcher()
    private val caches = mutableSetOf<DiskLruCache>()

    private val cacheDir = "/cache".toPath()
    private val journalFile = cacheDir / DiskLruCache.JOURNAL_FILE
    private val journalFileTmp = cacheDir / DiskLruCache.JOURNAL_FILE_TMP
    private val journalFileBackup = cacheDir / DiskLruCache.JOURNAL_FILE_BACKUP

    @BeforeTest
    fun before() {
        delegate = FakeFileSystem().apply { emulateUnix() }
        faultyFileSystem = CopyFaultFileSystem(delegate)
        fileSystem = NonAtomicMoveFileSystem(faultyFileSystem)
    }

    @AfterTest
    fun after() {
        for (cache in caches) cache.close()
        delegate.checkNoOpenFiles()
    }

    @Test
    fun writeReopenAndRead() {
        val cache = newCache()
        cache.write("k1", "A", "B")
        // Closing and reopening the cache rewrites the journal over an existing journal.
        cache.close()
        val reopened = newCache()

        assertFalse(fileSystem.exists(journalFileBackup))
        assertNotNull(reopened["k1"]).use { snapshot ->
            assertEquals("A", snapshot.readString(0))
            assertEquals("B", snapshot.readString(1))
        }
    }

    @Test
    fun restoresJournalFromBackup() {
        val cache = newCache()
        cache.write("k1", "A", "B")
        cache.close()
        delegate.atomicMove(journalFile, journalFileBackup)

        val reopened = newCache()

        assertNotNull(reopened["k1"]).use { snapshot ->
            assertEquals("B", snapshot.readString(1))
        }
    }

    @Test
    fun interruptedCopyToJournalUsesCompleteTemporaryJournal() {
        val cache = newCache()
        cache.write("k1", "k1", "k1")
        cache.write("k2", "k2", "k2")
        cache.close()
        // A crash while the journal rewrite copies journal.tmp to journal leaves a complete
        // journal.tmp, a complete backup and a journal that stops at a line boundary.
        val complete = delegate.read(journalFile) { readUtf8() }
        delegate.write(journalFileTmp) { writeUtf8(complete) }
        delegate.write(journalFileBackup) { writeUtf8(complete) }
        delegate.write(journalFile) { writeUtf8(complete.substringBeforeLast("CLEAN k2")) }

        val reopened = newCache()

        assertFalse(fileSystem.exists(journalFileTmp))
        assertFalse(fileSystem.exists(journalFileBackup))
        assertNotNull(reopened["k1"]).close()
        assertNotNull(reopened["k2"]).use { snapshot ->
            assertEquals("k2", snapshot.readString(0))
        }
    }

    @Test
    fun interruptedCopyAfterFailedRewriteUsesCompleteTemporaryJournal() {
        val cache = newCache()
        while (dispatcher.isIdle()) {
            cache.write("k1", "k1", "k1")
            cache.write("k2", "k2", "k2")
        }
        // The first rewrite fails while it copies journal.tmp to journal, so no journal stays.
        faultyFileSystem.fault = Fault.Fail
        dispatcher.runNextTask()
        assertFalse(fileSystem.exists(journalFile))
        // The retry crashes while it copies journal.tmp to journal and leaves a partial journal.
        faultyFileSystem.fault = Fault.Crash
        cache["k1"]!!.close()
        dispatcher.runNextTask()
        faultyFileSystem.fault = null

        // Restart on a copy of the files, because the crashed cache still holds them open.
        val restarted = FakeFileSystem().apply { emulateUnix() }
        restarted.createDirectories(cacheDir)
        for (file in delegate.list(cacheDir)) {
            restarted.write(file) { write(delegate.read(file) { readByteString() }) }
        }
        val reopened = DiskLruCache(
            NonAtomicMoveFileSystem(restarted), cacheDir, dispatcher, Long.MAX_VALUE, 100, 2,
        )
        reopened.initialize()
        caches += reopened

        assertNotNull(reopened["k1"]).close()
        assertNotNull(reopened["k2"]).close()
    }

    @Test
    fun commitOverExistingEntry() {
        val cache = newCache()
        cache.write("k1", "AAAA", "BBBB")

        cache.write("k1", "C", "DD")

        assertEquals(3, cache.size())
        assertNotNull(cache["k1"]).use { snapshot ->
            assertEquals("C", snapshot.readString(0))
            assertEquals("DD", snapshot.readString(1))
        }
        cache.close()
        val reopened = newCache()
        assertEquals(3, reopened.size())
        assertNotNull(reopened["k1"]).use { snapshot ->
            assertEquals("DD", snapshot.readString(1))
        }
    }

    @Test
    fun failedCopyOnCommitOfNewEntryRemovesEntry() {
        val cache = newCache()

        cache.failCommit("k1", "A", "B")

        assertEntryRemoved(cache, "k1")
    }

    @Test
    fun failedCopyOnCommitOverExistingEntryRemovesEntry() {
        val cache = newCache()
        cache.write("k1", "AA", "BB")

        cache.failCommit("k1", "C", "D")

        assertEntryRemoved(cache, "k1")
    }

    /** Commit [key] while the copy of its second file fails, then abort like Coil's callers do. */
    private fun DiskLruCache.failCommit(key: String, value0: String, value1: String) {
        val editor = edit(key)!!
        fileSystem.write(editor.file(0)) { writeUtf8(value0) }
        fileSystem.write(editor.file(1)) { writeUtf8(value1) }
        faultyFileSystem.faultFileName = "$key.1"
        faultyFileSystem.fault = Fault.Fail
        assertFailsWith<IOException> { editor.commit() }
        faultyFileSystem.fault = null
        editor.abort()
    }

    private fun assertEntryRemoved(cache: DiskLruCache, key: String) {
        assertEquals(0, cache.size())
        assertFalse(fileSystem.exists(cacheDir / "$key.0"))
        assertFalse(fileSystem.exists(cacheDir / "$key.1"))
        assertNull(cache[key])
        // The failed commit releases the entry for a new edit.
        assertNotNull(cache.edit(key)).abort()
        cache.close()
        val reopened = newCache()
        assertEquals(0, reopened.size())
        assertNull(reopened[key])
    }

    private fun newCache(): DiskLruCache {
        val cache = DiskLruCache(fileSystem, cacheDir, dispatcher, Long.MAX_VALUE, 100, 2)
        cache.initialize()
        caches += cache
        return cache
    }

    private fun DiskLruCache.write(key: String, value0: String, value1: String) {
        edit(key)!!.apply {
            fileSystem.write(file(0)) { writeUtf8(value0) }
            fileSystem.write(file(1)) { writeUtf8(value1) }
            commit()
        }
    }

    private fun DiskLruCache.Snapshot.readString(index: Int): String {
        return fileSystem.source(file(index)).buffer().use { it.readUtf8() }
    }
}

private enum class Fault { Fail, Crash }

/** Fails a copy to [faultFileName], or stops it halfway and keeps the partial file like a crash. */
private class CopyFaultFileSystem(delegate: FileSystem) : ForwardingFileSystem(delegate) {
    var fault: Fault? = null
    var faultFileName = DiskLruCache.JOURNAL_FILE

    override fun sink(file: Path, mustCreate: Boolean): Sink {
        val sink = super.sink(file, mustCreate)
        val fault = fault
        if (file.name != faultFileName || fault == null) return sink
        return object : ForwardingSink(sink) {
            override fun write(source: Buffer, byteCount: Long) {
                if (fault == Fault.Crash) super.write(source, byteCount / 2)
                throw IOException("copy to $faultFileName failed")
            }
        }
    }

    override fun delete(path: Path, mustExist: Boolean) {
        if (fault == Fault.Crash && path.name == faultFileName) {
            throw IOException("crash")
        }
        super.delete(path, mustExist)
    }
}
