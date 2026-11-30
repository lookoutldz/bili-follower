package io.github.lookoutldz.bilifollower.controller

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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files

@SpringBootTest
@AutoConfigureMockMvc
class GroupControllerTest @Autowired constructor(private val mvc: MockMvc) {

	@Test
	fun listGroupsIncludesVirtualItems() {
		mvc.perform(get("/api/groups").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$[0].kind").value("ALL"))
	}

	@Test
	fun writeWithoutCsrfHeaderIs403() {
		mvc.perform(
			post("/api/groups/12/members:move").header(HttpHeaders.HOST, "localhost")
				.contentType(MediaType.APPLICATION_JSON).content("""{"mids":[1]}"""),
		).andExpect(status().isForbidden)
	}

	@Test
	fun emptyMidsIs400() {
		mvc.perform(
			post("/api/groups/12/members:move").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1")
				.contentType(MediaType.APPLICATION_JSON).content("""{"mids":[]}"""),
		).andExpect(status().isBadRequest).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
	}

	@Test
	fun specialGroupTargetIs400WithMessage() {
		mvc.perform(
			post("/api/groups/0/members:move").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1")
				.contentType(MediaType.APPLICATION_JSON).content("""{"mids":[1]}"""),
		).andExpect(status().isBadRequest).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.message").value("不能这样修改默认分组或特别关注"))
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
