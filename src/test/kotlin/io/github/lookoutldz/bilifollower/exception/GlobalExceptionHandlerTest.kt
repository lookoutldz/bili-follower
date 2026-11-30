package io.github.lookoutldz.bilifollower.exception

import io.github.lookoutldz.bilifollower.support.TestGates
import org.junit.jupiter.api.Test
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertFailsWith

class GlobalExceptionHandlerTest {

	@RestController
	class ThrowingController {
		@GetMapping("/login") fun login(): String = throw NotLoggedInException()
		@GetMapping("/cooldown") fun cooldown(): String = throw RiskCooldownException(Duration.ofSeconds(90))
		@GetMapping("/stopped") fun stopped(): String = throw RiskCooldownException(null)
		@GetMapping("/risk") fun risk(): String = throw RiskControlException(-352)
		@GetMapping("/bili") fun bili(): String = throw BilibiliApiException(22001, "bilibili says no")
		@GetMapping("/gone") fun gone(): String = throw AsyncRequestNotUsableException("Broken pipe")
		@GetMapping("/stream-boom") fun streamBoom(response: jakarta.servlet.http.HttpServletResponse): String {
			response.contentType = "text/event-stream"
			response.flushBuffer()
			throw IllegalStateException("x")
		}
		@GetMapping("/boom") fun boom(): String = throw IllegalStateException("secret internal detail")
		@PostMapping("/body") fun body(@RequestBody m: Map<String, String>): String = "ok"
		@GetMapping("/required") fun required(@RequestParam x: Int): String = "ok$x"
	}

	private class MutableClock(var now: Instant) : Clock() {
		override fun getZone() = ZoneOffset.UTC
		override fun withZone(zone: java.time.ZoneId?): Clock = this
		override fun instant(): Instant = now
	}

	private val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
	private val gate = TestGates.gate(clock)

	private val mvc: MockMvc = MockMvcBuilders.standaloneSetup(ThrowingController())
		.setControllerAdvice(GlobalExceptionHandler(ErrorResponses(gate)))
		.build()

	private fun riskHit() = assertFailsWith<RiskControlException> { gate.execute { throw RiskControlException(-352) } }

	@Test
	fun notLoggedIn() {
		mvc.perform(get("/login")).andExpect(status().isUnauthorized).andExpect(jsonPath("$.code").value("NOT_LOGGED_IN"))
	}

	@Test
	fun riskCooldownCarriesRetryAfter() {
		mvc.perform(get("/cooldown")).andExpect(status().isTooManyRequests)
			.andExpect(jsonPath("$.code").value("RISK_COOLDOWN"))
			.andExpect(jsonPath("$.retryAfterSeconds").value(90))
	}

	@Test
	fun stoppedHasNoRetryAfter() {
		mvc.perform(get("/stopped")).andExpect(status().isTooManyRequests)
			.andExpect(jsonPath("$.code").value("RISK_COOLDOWN"))
			.andExpect(jsonPath("$.retryAfterSeconds").doesNotExist())
			.andExpect(jsonPath("$.message").value("已因风控停止：建议等待数小时后在页面上点「恢复」"))
	}

	@Test
	fun riskControl() {
		mvc.perform(get("/risk")).andExpect(status().isTooManyRequests).andExpect(jsonPath("$.code").value("RISK_CONTROL"))
	}

	@Test
	fun riskControlCarriesGateCooldownAfterHit() {
		riskHit()

		mvc.perform(get("/risk")).andExpect(status().isTooManyRequests)
			.andExpect(jsonPath("$.code").value("RISK_CONTROL"))
			.andExpect(jsonPath("$.retryAfterSeconds").value(3600))
	}

	@Test
	fun riskControlWhenStoppedHasNoRetryAfterAndSaysResume() {
		repeat(TestGates.DEFAULT_TUNING.maxConsecutiveHits) {
			riskHit()
			clock.now = clock.now.plus(Duration.ofHours(9))
		}

		mvc.perform(get("/risk")).andExpect(status().isTooManyRequests)
			.andExpect(jsonPath("$.code").value("RISK_CONTROL"))
			.andExpect(jsonPath("$.retryAfterSeconds").doesNotExist())
			.andExpect(jsonPath("$.message").value("已因风控停止：建议等待数小时后在页面上点「恢复」"))
	}

	@Test
	fun bilibiliError() {
		mvc.perform(get("/bili")).andExpect(status().isBadGateway)
			.andExpect(jsonPath("$.code").value("BILIBILI_ERROR"))
			.andExpect(jsonPath("$.message").value("bilibili says no"))
	}

	@Test
	fun validationFailure() {
		mvc.perform(get("/required?x=abc")).andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
	}

	@Test
	fun unknownErrorHidesDetails() {
		mvc.perform(get("/boom")).andExpect(status().isInternalServerError)
			.andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
			.andExpect(jsonPath("$.message").value("服务器内部错误"))
	}

	@Test
	fun malformedBodyIsValidationFailure() {
		mvc.perform(
			org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/body")
				.contentType("application/json").content("{not json"),
		).andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.message").value("请求参数不合法"))
	}

	@Test
	fun disconnectedClientGetsNoBody() {
		mvc.perform(get("/gone")).andExpect(status().isNoContent)
			.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(""))
	}

	@Test
	fun eventStreamErrorsGetNoJsonBody() {
		// Committed response: the 200 already sent stays, and no JSON body is written.
		mvc.perform(get("/stream-boom")).andExpect(status().isOk)
			.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(""))
	}
}
