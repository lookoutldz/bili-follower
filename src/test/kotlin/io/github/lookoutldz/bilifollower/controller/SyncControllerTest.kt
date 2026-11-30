package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.entity.Setting
import io.github.lookoutldz.bilifollower.repository.SettingRepository
import org.junit.jupiter.api.BeforeEach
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
class SyncControllerTest @Autowired constructor(
	private val mvc: MockMvc,
	private val settings: SettingRepository,
) {

	@BeforeEach
	fun reset() {
		settings.deleteAll()
	}

	private fun getStatus() =
		mvc.perform(get("/api/sync/status").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))

	@Test
	fun statusIsNullBeforeFirstSync() {
		getStatus().andExpect(status().isOk).andExpect(jsonPath("$.lastSyncedAt").value(null as Any?))
	}

	@Test
	fun statusReturnsLastSyncTime() {
		settings.save(Setting("last_synced_at", "2026-11-30T08:00:00Z"))

		getStatus().andExpect(status().isOk).andExpect(jsonPath("$.lastSyncedAt").value("2026-11-30T08:00:00Z"))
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
