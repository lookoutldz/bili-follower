package io.github.lookoutldz.bilifollower.component.bilibili

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class WbiSignerTest {

	private val imgKey = "7cd084941338484aae1ad9425b84077c"
	private val subKey = "4932caff0ff746eab6f01bf08b70ac45"

	@Test
	fun mixinKeyMatchesDocumentedVector() {
		assertEquals("ea1db124af3c7062474693fa704f4ff8", WbiSigner.mixinKey(imgKey, subKey))
	}

	@Test
	fun signMatchesDocumentedVector() {
		val mixin = WbiSigner.mixinKey(imgKey, subKey)
		val signed = WbiSigner.sign(linkedMapOf("foo" to "114", "bar" to "514", "zab" to 1919810), mixin, 1702204169L)

		assertEquals("8f6f2b5b3d485fe1886cec6a0be8c5d4", signed["w_rid"])
		assertEquals("1702204169", signed["wts"])
		assertEquals("514", signed["bar"])
		assertEquals("1919810", signed["zab"])
	}

	@Test
	fun specialCharactersAreStrippedFromValues() {
		val signed = WbiSigner.sign(mapOf("q" to "a!b'c(d)e*f"), "k".repeat(32), 1L)

		assertEquals("abcdef", signed["q"])
	}

	@Test
	fun nullParamsAreDroppedAndKeysAreSorted() {
		val mixin = "k".repeat(32)
		val a = WbiSigner.sign(linkedMapOf("b" to 2, "a" to 1, "n" to null), mixin, 5L)
		val b = WbiSigner.sign(linkedMapOf("a" to 1, "b" to 2), mixin, 5L)

		assertFalse("n" in a)
		assertEquals(b["w_rid"], a["w_rid"])
		assertEquals(listOf("a", "b", "w_rid", "wts"), a.keys.sorted())
	}
}
