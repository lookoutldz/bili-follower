package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersonAttemptTest {

	private fun failing(code: Int = 22009, message: String = "nope"): () -> Unit = { throw BilibiliApiException(code, message) }

	@Test
	fun successResetsTheRun() {
		val attempt = PersonAttempt.run(4) {}

		assertTrue(attempt.succeeded)
		assertEquals(0, attempt.consecutiveFailures)
		assertNull(attempt.stopMessage)
	}

	@Test
	fun failuresCountUpAndTheFifthStops() {
		val fourth = PersonAttempt.run(3, failing())
		assertFalse(fourth.succeeded)
		assertEquals(4, fourth.consecutiveFailures)
		assertNull(fourth.stopMessage)

		val fifth = PersonAttempt.run(4, failing(message = "请求错误"))
		assertEquals(5, fifth.consecutiveFailures)
		assertEquals("连续 5 人失败，已停止：请求错误", fifth.stopMessage)
	}

	@Test
	fun transportAndRunnerHandledErrorsPropagate() {
		assertFailsWith<BilibiliApiException> { PersonAttempt.run(0, failing(code = -1)) }
		assertFailsWith<RiskControlException> { PersonAttempt.run(0) { throw RiskControlException(-352) } }
	}

	@Test
	fun describesTheOutcomeForTheLog() {
		assertEquals("ok", PersonAttempt.run(0) {}.describe())
		assertEquals("skip", PersonAttempt.SKIPPED.describe())
		assertEquals("failed code=22009", PersonAttempt.run(0, failing()).describe())
	}
}
