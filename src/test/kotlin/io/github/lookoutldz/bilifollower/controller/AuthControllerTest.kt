package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.support.Fixtures
import io.github.lookoutldz.bilifollower.support.MockBilibiliConfig
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files
import kotlin.test.assertFalse

@SpringBootTest
@AutoConfigureMockMvc
@Import(MockBilibiliConfig::class)
class AuthControllerTest @Autowired constructor(
	private val mvc: MockMvc,
	private val server: MockRestServiceServer,
	private val store: CredentialStore,
) {

	private fun json(name: String) = withSuccess(Fixtures.load(name), MediaType.APPLICATION_JSON)

	@BeforeEach
	fun reset() {
		server.reset()
		store.clear()
	}

	@Test
	fun meWithoutLoginIs401() {
		mvc.perform(get("/api/auth/me").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isUnauthorized)
			.andExpect(jsonPath("$.code").value("NOT_LOGGED_IN"))
	}

	@Test
	fun meWhenBilibiliSaysLoggedOutIs401() {
		store.save(mapOf("SESSDATA" to "secret-sess", "bili_jct" to "secret-jct"))
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav")).andRespond(json("nav_not_logged_in.json"))
		mvc.perform(get("/api/auth/me").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isUnauthorized)
			.andExpect(jsonPath("$.code").value("NOT_LOGGED_IN"))
	}

	@Test
	fun meNeverExposesCookies() {
		store.save(mapOf("SESSDATA" to "secret-sess", "bili_jct" to "secret-jct"))
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav")).andRespond(json("nav.json"))

		val body = mvc.perform(get("/api/auth/me").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.mid").value(12345))
			.andExpect(jsonPath("$.uname").value("tester"))
			.andReturn().response.contentAsString

		for (forbidden in listOf("SESSDATA", "bili_jct", "secret-sess", "secret-jct", "cookies")) {
			assertFalse(body.contains(forbidden), "response leaked $forbidden")
		}
	}

	@Test
	fun createQrEndpoint() {
		server.expect(requestTo("https://passport.bilibili.com/x/passport-login/web/qrcode/generate"))
			.andRespond(json("qrcode_generate.json"))
		mvc.perform(post("/api/auth/qrcode").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.key").value("KEY123"))
	}

	@Test
	fun pollEndpoint() {
		server.expect(requestTo("https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=KEY123"))
			.andRespond(json("qrcode_poll_waiting.json"))
		mvc.perform(get("/api/auth/qrcode/KEY123").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.state").value("WAITING"))
	}

	@Test
	fun logoutClearsCredentials() {
		store.save(mapOf("SESSDATA" to "s"))
		mvc.perform(post("/api/auth/logout").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isNoContent)
		assertFalse(store.cookies().isNotEmpty())
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
			registry.add("bili-follower.gate.min-interval") { "0s" }
		}
	}
}
