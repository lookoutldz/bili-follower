package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.Video
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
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
import java.time.Instant

/** Pins the JSON field names the frontend relies on. */
@SpringBootTest
@AutoConfigureMockMvc
class FollowerJsonContractTest @Autowired constructor(
	private val mvc: MockMvc,
	private val followers: FollowerRepository,
	private val videos: VideoRepository,
) {

	@Test
	fun followerCardJsonFieldNames() {
		val now = Instant.now()
		followers.save(
			Follower(
				mid = 777, uname = "u", face = "", sign = "", officialDesc = "desc", officialType = 0, vipStatus = 0,
				isMutual = true, followedAt = now, isDeactivated = false, lastUploadAt = now, uploadsCheckedAt = null,
				syncedAt = now, quietSince = now,
			),
		)
		videos.save(Video("BV1", 777, "t", "c", now, 10, VideoSource.entries.first()))

		mvc.perform(get("/api/followers").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.items[0].mid").value(777))
			.andExpect(jsonPath("$.items[0].isMutual").value(true))
			.andExpect(jsonPath("$.items[0].isDeactivated").value(false))
			.andExpect(jsonPath("$.items[0].isSpecial").value(false))
			.andExpect(jsonPath("$.items[0].isPending").value(false))
			.andExpect(jsonPath("$.items[0].officialDesc").value("desc"))
			.andExpect(jsonPath("$.items[0].followedAt").exists())
			.andExpect(jsonPath("$.items[0].lastUploadAt").exists())
			.andExpect(jsonPath("$.items[0].quietSince").exists())
			.andExpect(jsonPath("$.items[0].tagIds").isArray)
			.andExpect(jsonPath("$.items[0].recentVideos[0].bvid").value("BV1"))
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
