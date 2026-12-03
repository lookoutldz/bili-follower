package io.github.lookoutldz.bilifollower.component.ui

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class LocalPagePolicyTest {

	private val policy = LocalPagePolicy(9123)

	@Test
	fun acceptsOnlyThePagesOfThisApp() {
		listOf(
			"http://localhost:9123/",
			"http://localhost:9123/tasks?x=1",
			"http://127.0.0.1:9123/settings",
			"http://LOCALHOST:9123/",
			"about:blank",
		).forEach { assertEquals(true, policy.isLocal(it), it) }
	}

	@Test
	fun rejectsEverythingElse() {
		listOf(
			"http://localhost:9124/",
			"https://localhost:9123/",
			"http://localhost.evil.com:9123/",
			"http://evil.com@localhost:9123/",
			"https://space.bilibili.com/1",
			"https://www.bilibili.com/video/BV1xx",
			"blob:http://localhost:9123/abc",
			"javascript:alert(1)",
			"not a url",
		).forEach { assertEquals(false, policy.isLocal(it), it) }
	}
}
