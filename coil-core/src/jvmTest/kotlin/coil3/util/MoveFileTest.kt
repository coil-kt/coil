package coil3.util

import coil3.disk.FaultyFileSystem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import okio.FileNotFoundException
import okio.IOException
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class MoveFileTest {

    private lateinit var delegate: FakeFileSystem
    private lateinit var faulty: FaultyFileSystem

    private val source = "/dir/source".toPath()
    private val target = "/dir/target".toPath()

    @BeforeTest
    fun before() {
        delegate = FakeFileSystem().apply { emulateUnix() }
        delegate.createDirectory("/dir".toPath())
        faulty = FaultyFileSystem(delegate)
    }

    @AfterTest
    fun after() {
        delegate.checkNoOpenFiles()
    }

    @Test
    fun atomicMove() {
        delegate.write(source) { writeUtf8("new") }
        delegate.write(target) { writeUtf8("old") }

        delegate.moveFile(source, target)

        assertFalse(delegate.exists(source))
        assertEquals("new", delegate.read(target) { readUtf8() })
    }

    @Test
    fun copyAndDeleteIfAtomicMoveIsNotSupported() {
        val fileSystem = NonAtomicMoveFileSystem(delegate)
        delegate.write(source) { writeUtf8("new") }
        delegate.write(target) { writeUtf8("old") }

        fileSystem.moveFile(source, target)

        assertFalse(delegate.exists(source))
        assertEquals("new", delegate.read(target) { readUtf8() })
    }

    @Test
    fun otherErrorsAreNotHandled() {
        delegate.write(source) { writeUtf8("new") }
        faulty.setFaultyRename(source, true)

        assertFailsWith<IOException> { faulty.moveFile(source, target) }

        assertEquals("new", delegate.read(source) { readUtf8() })
        assertFalse(delegate.exists(target))
    }

    @Test
    fun missingSourceKeepsExistingTarget() {
        val fileSystem = NonAtomicMoveFileSystem(delegate)
        delegate.write(target) { writeUtf8("old") }

        assertFailsWith<FileNotFoundException> { fileSystem.moveFile(source, target) }

        assertEquals("old", delegate.read(target) { readUtf8() })
    }

    @Test
    fun failedCopyDeletesPartialTargetAndKeepsSource() {
        val fileSystem = NonAtomicMoveFileSystem(faulty)
        delegate.write(source) { writeUtf8("new") }
        delegate.write(target) { writeUtf8("old") }
        faulty.setFaultyWrite(target, true)

        assertFailsWith<IOException> { fileSystem.moveFile(source, target) }

        assertEquals("new", delegate.read(source) { readUtf8() })
        assertFalse(delegate.exists(target))
    }
}
