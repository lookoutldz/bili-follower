package io.github.lookoutldz.bilifollower.config

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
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
class LocalAccessFilterIntegrationTest(@Autowired private val mvc: MockMvc) {

	@Test
	fun filterIsActiveInRealApplication() {
		mvc.perform(get("/anything").header(HttpHeaders.HOST, "evil.com"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
	}

	@Test
	fun localhostIsNotRejectedByFilter() {
		val result = mvc.perform(get("/anything").header(HttpHeaders.HOST, "localhost")).andReturn()
		check(result.response.status != 403) { "unexpected 403: ${result.response.contentAsString}" }
	}

	@Test
	fun crossSiteGetWithoutClientHeaderIsRejectedByInterceptor() {
		mvc.perform(get("/api/auth/me").header(HttpHeaders.HOST, "localhost"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("MISSING_CLIENT_HEADER"))
	}

	@Test
	fun getWithClientHeaderReachesController() {
		mvc.perform(get("/api/auth/me").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isUnauthorized)
			.andExpect(jsonPath("$.code").value("NOT_LOGGED_IN"))
	}

	@Test
	fun crossSiteFetchMetadataIsForbidden() {
		mvc.perform(
			get("/api/auth/me").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1")
				.header("Sec-Fetch-Site", "cross-site"),
		).andExpect(status().isForbidden).andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"))
	}

	@Test
	fun staticResourcesDoNotNeedClientHeader() {
		val result = mvc.perform(get("/index.html").header(HttpHeaders.HOST, "localhost")).andReturn()
		check(result.response.status != 403) { "unexpected 403: ${result.response.contentAsString}" }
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
