package io.github.lookoutldz.bilifollower.exception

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
import java.time.Duration

class GlobalExceptionHandlerTest {

	@RestController
	class ThrowingController {
		@GetMapping("/login") fun login(): String = throw NotLoggedInException()
		@GetMapping("/cooldown") fun cooldown(): String = throw RiskCooldownException(Duration.ofSeconds(90))
		@GetMapping("/stopped") fun stopped(): String = throw RiskCooldownException(null)
		@GetMapping("/risk") fun risk(): String = throw RiskControlException(-352)
		@GetMapping("/bili") fun bili(): String = throw BilibiliApiException(22001, "bilibili says no")
		@GetMapping("/boom") fun boom(): String = throw IllegalStateException("secret internal detail")
		@PostMapping("/body") fun body(@RequestBody m: Map<String, String>): String = "ok"
		@GetMapping("/required") fun required(@RequestParam x: Int): String = "ok$x"
	}

	private val mvc: MockMvc = MockMvcBuilders.standaloneSetup(ThrowingController())
		.setControllerAdvice(GlobalExceptionHandler())
		.build()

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
	}

	@Test
	fun riskControl() {
		mvc.perform(get("/risk")).andExpect(status().isTooManyRequests).andExpect(jsonPath("$.code").value("RISK_CONTROL"))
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
			.andExpect(jsonPath("$.message").value("Internal server error"))
	}

	@Test
	fun malformedBodyIsValidationFailure() {
		mvc.perform(
			org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/body")
				.contentType("application/json").content("{not json"),
		).andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.message").value("Request validation failed"))
	}
}
