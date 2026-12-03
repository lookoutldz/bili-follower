package io.github.lookoutldz.bilifollower.component.ui

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JcefBundleTest {

	@TempDir
	lateinit var dir: Path

	@Test
	fun completeWhenMetaAndLockExist() {
		Files.writeString(dir.resolve("build_meta.json"), "{}")
		Files.createFile(dir.resolve("install.lock"))

		assertTrue(JcefBundle.isComplete(dir))
	}

	@Test
	fun incompleteWithoutLock() {
		Files.writeString(dir.resolve("build_meta.json"), "{}")

		assertFalse(JcefBundle.isComplete(dir))
	}

	@Test
	fun incompleteWithoutMeta() {
		Files.createFile(dir.resolve("install.lock"))

		assertFalse(JcefBundle.isComplete(dir))
	}

	@Test
	fun incompleteWhenUnsetOrMissing() {
		assertFalse(JcefBundle.isComplete(null))
		assertFalse(JcefBundle.isComplete(dir.resolve("nope")))
	}
}
