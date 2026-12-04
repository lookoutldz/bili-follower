package io.github.lookoutldz.bilifollower.component.ui.jcef

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class JsonFileNameTest {

	@Test
	fun addsMissingExtension() {
		assertEquals(Path.of("/tmp/follows.json"), withJsonExtension(Path.of("/tmp/follows")))
	}

	@Test
	fun keepsExistingExtensionInAnyCase() {
		assertEquals(Path.of("/tmp/follows.json"), withJsonExtension(Path.of("/tmp/follows.json")))
		assertEquals(Path.of("/tmp/follows.JSON"), withJsonExtension(Path.of("/tmp/follows.JSON")))
	}

	@Test
	fun addsExtensionAfterOtherDots() {
		assertEquals(Path.of("/tmp/follows.2026-12-04.json"), withJsonExtension(Path.of("/tmp/follows.2026-12-04")))
	}
}
