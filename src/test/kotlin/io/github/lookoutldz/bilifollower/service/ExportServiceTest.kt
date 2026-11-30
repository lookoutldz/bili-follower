package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.entity.Video
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.time.Instant
import kotlin.test.assertEquals

@SpringBootTest
class ExportServiceTest @Autowired constructor(
	private val service: ExportService,
	private val followers: FollowerRepository,
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
) {

	@BeforeEach
	fun reset() {
		followerGroups.deleteAll()
		videos.deleteAll()
		followers.deleteAll()
		groups.deleteAll()
		groups.save(FollowGroup(0, "默认分组", 0, true))
		groups.save(FollowGroup(7, "科技", 0, false))
		groups.save(FollowGroup(8, "游戏", 0, false))
	}

	private fun follower(mid: Long, followedAt: Instant?) = followers.save(
		Follower(
			mid = mid, uname = "u$mid", face = "", sign = "s$mid", officialDesc = null, officialType = -1, vipStatus = 0,
			isMutual = false, followedAt = followedAt, isDeactivated = false, lastUploadAt = null,
			uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = null,
		),
	)

	@Test
	fun `exports group names and the three most recent titles`() {
		follower(1, Instant.parse("2025-01-01T00:00:00Z"))
		follower(2, null)
		followerGroups.save(FollowerGroup(1, 8))
		followerGroups.save(FollowerGroup(1, 7))
		followerGroups.save(FollowerGroup(1, 0))
		for ((i, t) in listOf("a", "b", "c", "d").withIndex()) {
			videos.save(Video("BV$i", 1, t, "", Instant.EPOCH.plusSeconds(i.toLong()), 1, VideoSource.UPLOADS))
		}

		val file = service.export()

		assertEquals("bili-follower/v1", file.format)
		assertEquals(listOf(1L, 2L), file.followings.map { it.mid })
		val first = file.followings[0]
		assertEquals("u1", first.uname)
		assertEquals("s1", first.sign)
		assertEquals(listOf("科技", "游戏"), first.groups)
		assertEquals(Instant.parse("2025-01-01T00:00:00Z"), first.followedAt)
		assertEquals(listOf("d", "c", "b"), first.recentTitles)
		assertEquals(emptyList(), file.followings[1].groups)
		assertEquals(emptyList(), file.followings[1].recentTitles)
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
