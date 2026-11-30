package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.repository.SettingRepository
import io.github.lookoutldz.bilifollower.service.SettingsService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@SpringBootTest
@AutoConfigureMockMvc
class GateControllerTest @Autowired constructor(
	private val mvc: MockMvc,
	private val gate: BilibiliGate,
	private val settingsService: SettingsService,
	private val settings: SettingRepository,
) {

	@AfterEach
	fun reset() {
		settingsService.update(AppSettings())
		gate.resumeManually()
	}

	private fun stopGate() {
		settingsService.update(AppSettings(maxConsecutiveHits = 1))
		assertFailsWith<RiskControlException> { gate.execute { throw RiskControlException(-412) } }
		assertEquals(GateMode.STOPPED, gate.status().mode)
	}

	@Test
	fun getReturnsStatus() {
		mvc.perform(get("/api/gate").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.mode").value("OPEN"))
			.andExpect(jsonPath("$.cooldownUntil").value(null as Any?))
			.andExpect(jsonPath("$.retryAfterSeconds").value(null as Any?))
			.andExpect(jsonPath("$.consecutiveHits").value(0))
	}

	@Test
	fun resumeWhenOpenIs400() {
		mvc.perform(post("/api/gate:resume").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.message").value("当前不需要恢复"))
	}

	@Test
	fun resumeWhenStoppedOpensAndPersists() {
		stopGate()
		mvc.perform(get("/api/gate").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(jsonPath("$.mode").value("STOPPED"))
			.andExpect(jsonPath("$.consecutiveHits").value(1))
		assertContains(settings.findById("gate_state").get().value, "\"STOPPED\"")

		mvc.perform(post("/api/gate:resume").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.mode").value("OPEN"))
			.andExpect(jsonPath("$.consecutiveHits").value(0))

		assertEquals(GateMode.OPEN, gate.status().mode)
		assertContains(settings.findById("gate_state").get().value, "\"OPEN\"")
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
		}
	}
}
