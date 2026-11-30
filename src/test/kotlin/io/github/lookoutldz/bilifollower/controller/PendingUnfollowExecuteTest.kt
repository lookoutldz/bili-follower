package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.JobRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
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
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files
import java.time.Instant

@SpringBootTest
@AutoConfigureMockMvc
@Import(MockBilibiliConfig::class)
class PendingUnfollowExecuteTest @Autowired constructor(
	private val mvc: MockMvc,
	private val jobs: JobRepository,
	private val followers: FollowerRepository,
	private val pending: PendingUnfollowRepository,
) {

	@BeforeEach
	fun clean() {
		jobs.deleteAll()
		pending.deleteAll()
		followers.deleteAll()
	}

	private fun listed(vararg mids: Long) {
		for (mid in mids) {
			followers.save(
				Follower(
					mid = mid, uname = "u$mid", face = "", sign = "", officialDesc = null, officialType = -1,
					vipStatus = 0, isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
					uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = null,
				),
			)
			pending.save(PendingUnfollow(mid, Instant.EPOCH.plusSeconds(mid), null))
		}
	}

	private fun execute(body: String, header: Boolean = true): ResultActions {
		val request = post("/api/pending-unfollows:execute").header(HttpHeaders.HOST, "localhost")
			.contentType(MediaType.APPLICATION_JSON).content(body)
		if (header) request.header("X-Bili-Follower", "1")
		return mvc.perform(request)
	}

	@Test
	fun `queues an unfollow job for the whole list`() {
		listed(1, 2, 3)

		execute("""{"pace":"NIGHT"}""")
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.type").value("UNFOLLOW"))
			.andExpect(jsonPath("$.status").value("QUEUED"))
			.andExpect(jsonPath("$.pace").value("NIGHT"))
			.andExpect(jsonPath("$.total").value(3))
	}

	@Test
	fun `restricts the job to the requested mids`() {
		listed(1, 2, 3)

		execute("""{"pace":"NORMAL","mids":[2,3]}""")
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.total").value(2))
	}

	@Test
	fun `rejects an empty list`() {
		execute("""{"pace":"NORMAL"}""")
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.message").value("待取关清单为空"))
	}

	@Test
	fun `rejects a second unfinished unfollow job`() {
		listed(1)
		execute("""{"pace":"NORMAL"}""").andExpect(status().isOk)

		execute("""{"pace":"NORMAL"}""")
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.message").value("已有同类任务未完成"))
	}

	@Test
	fun `rejects an unknown pace, a missing pace and an empty mids array`() {
		listed(1)
		execute("""{"pace":"FAST"}""").andExpect(status().isBadRequest)
		execute("""{}""").andExpect(status().isBadRequest)
		execute("""{"pace":"NORMAL","mids":[]}""").andExpect(status().isBadRequest)
	}

	@Test
	fun `requires the client header`() {
		listed(1)
		execute("""{"pace":"NORMAL"}""", header = false).andExpect(status().isForbidden)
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
