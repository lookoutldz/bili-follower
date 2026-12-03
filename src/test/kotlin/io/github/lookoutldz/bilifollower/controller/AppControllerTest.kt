package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.component.ApplicationShutdown
import io.github.lookoutldz.bilifollower.component.ui.UiKind
import io.github.lookoutldz.bilifollower.component.ui.UiManager
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files

@SpringBootTest
@AutoConfigureMockMvc
class AppControllerTest @Autowired constructor(private val mvc: MockMvc) {

	@MockitoBean
	private lateinit var shutdown: ApplicationShutdown

	@MockitoBean
	private lateinit var ui: UiManager

	@Test
	fun quitIsAcceptedAndRequestsShutdown() {
		mvc.perform(post("/api/app:quit").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isAccepted)

		verify(shutdown).request()
	}

	@Test
	fun quitWithoutClientHeaderIsRejected() {
		mvc.perform(post("/api/app:quit").header(HttpHeaders.HOST, "localhost"))
			.andExpect(status().isForbidden)

		verify(shutdown, never()).request()
	}

	@Test
	fun appInfoReportsTheUiKind() {
		`when`(ui.kind).thenReturn(UiKind.WINDOW)

		mvc.perform(get("/api/app").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.ui").value("WINDOW"))
	}

	@Test
	fun showIsNoContentAndShowsTheUi() {
		mvc.perform(post("/api/app:show").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isNoContent)

		verify(ui).show()
	}

	@Test
	fun showWithoutClientHeaderIsRejected() {
		mvc.perform(post("/api/app:show").header(HttpHeaders.HOST, "localhost"))
			.andExpect(status().isForbidden)

		verify(ui, never()).show()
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
