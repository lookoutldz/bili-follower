package io.github.lookoutldz.bilifollower.config

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.assertEquals

class DataDirInitializerTest {

	@Test
	fun createsDirWith700AndDbWith600(@TempDir tmp: Path) {
		val dataDir = tmp.resolve("nested/.bili-follower")

		val dbFile = DataDirInitializer.initialize(dataDir)

		assertEquals(dataDir.resolve("bili-follower.db"), dbFile)
		assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(dataDir)))
		assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(dbFile)))
	}
}
