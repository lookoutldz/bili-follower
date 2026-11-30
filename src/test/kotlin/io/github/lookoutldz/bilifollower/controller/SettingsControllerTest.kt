package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.service.SettingsService
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
class SettingsControllerTest @Autowired constructor(
	private val mvc: MockMvc,
	private val service: SettingsService,
) {

	@AfterEach
	fun reset() {
		service.update(AppSettings())
	}

	private fun putSettings(body: String) = mvc.perform(
		put("/api/settings").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1")
			.contentType(MediaType.APPLICATION_JSON).content(body),
	)

	@Test
	fun getReturnsDefaults() {
		mvc.perform(get("/api/settings").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.feedLookbackDays").value(180))
			.andExpect(jsonPath("$.cooldownBaseMinutes").value(60))
	}

	@Test
	fun putSavesValidSettings() {
		putSettings("""{"relationWriteCap":20}""")
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.relationWriteCap").value(20))

		assertEquals(20, service.get().relationWriteCap)
	}

	@Test
	fun putInvalidIs400WithChineseMessage() {
		putSettings("""{"cooldownBaseMinutes":500,"cooldownMaxMinutes":480}""")
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.message").value("冷却基础时长不能大于冷却最长时长"))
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
