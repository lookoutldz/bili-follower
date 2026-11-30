package io.github.lookoutldz.bilifollower.controller

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files

@SpringBootTest
@AutoConfigureMockMvc
class FollowerControllerTest @Autowired constructor(private val mvc: MockMvc) {

	private fun getJson(url: String) =
		mvc.perform(get(url).header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))

	@Test
	fun listBindsQueryParameters() {
		getJson("/api/followers?scope=UNGROUPED&sort=NAME_ASC&page=1&size=10")
			.andExpect(status().isOk).andExpect(jsonPath("$.size").value(10)).andExpect(jsonPath("$.items").isArray)
	}

	@Test
	fun oversizedPageIs400() {
		getJson("/api/followers?size=500").andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
	}

	@Test
	fun badEnumIs400() {
		getJson("/api/followers?scope=NOPE").andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
	}

	@Test
	fun groupScopeWithoutTagIs400() {
		getJson("/api/followers?scope=GROUP").andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
	}

	@Test
	fun unknownDetailIs400() {
		getJson("/api/followers/424242").andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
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
