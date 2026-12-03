package io.github.lookoutldz.bilifollower.config

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.AclEntryFlag
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.assertEquals

class DataDirInitializerTest {

	@Test
	@DisabledOnOs(OS.WINDOWS)
	fun createsDirWith700AndDbWith600(@TempDir tmp: Path) {
		val dataDir = tmp.resolve("nested/.bili-follower")

		val dbFile = DataDirInitializer.initialize(dataDir)

		assertEquals(dataDir.resolve("bili-follower.db"), dbFile)
		assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(dataDir)))
		assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(dbFile)))
	}

	@Test
	@EnabledOnOs(OS.WINDOWS)
	fun restrictsDirAndDbToOwnerAcl(@TempDir tmp: Path) {
		val dataDir = tmp.resolve("nested/.bili-follower")

		val dbFile = DataDirInitializer.initialize(dataDir)

		assertEquals(dataDir.resolve("bili-follower.db"), dbFile)
		for (path in listOf(dataDir, dbFile)) {
			val view = Files.getFileAttributeView(path, AclFileAttributeView::class.java)
			val entries = view.acl
			assertEquals(1, entries.size, "ACL of $path: $entries")
			assertEquals(AclEntryType.ALLOW, entries.single().type())
			assertEquals(view.owner, entries.single().principal())
		}
		assertEquals(
			setOf(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT),
			Files.getFileAttributeView(dataDir, AclFileAttributeView::class.java).acl.single().flags(),
		)
	}

	@Test
	fun repeatedInitializationKeepsExistingDb(@TempDir tmp: Path) {
		val dbFile = DataDirInitializer.initialize(tmp)
		Files.writeString(dbFile, "existing")

		DataDirInitializer.initialize(tmp)

		assertEquals("existing", Files.readString(dbFile))
	}
}
