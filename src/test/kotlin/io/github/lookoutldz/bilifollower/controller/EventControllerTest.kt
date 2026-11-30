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
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
class EventControllerTest @Autowired constructor(private val mvc: MockMvc) {

	@Test
	fun streamsGateEventFirst() {
		val result = mvc.perform(
			get("/api/events").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1")
				.accept(MediaType.TEXT_EVENT_STREAM),
		).andExpect(request().asyncStarted()).andReturn()

		assertTrue(result.response.contentType.orEmpty().startsWith("text/event-stream"), result.response.contentType)
		val body = result.response.contentAsString
		assertTrue(body.startsWith("event:gate\n"), body)
		assertTrue("\"mode\":\"OPEN\"" in body, body)
	}

	@Test
	fun withoutClientHeaderIsForbidden() {
		mvc.perform(get("/api/events").header(HttpHeaders.HOST, "localhost")).andExpect(status().isForbidden)
	}

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun props(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { Files.createTempDirectory("event-test").toString() }
		}
	}
}
