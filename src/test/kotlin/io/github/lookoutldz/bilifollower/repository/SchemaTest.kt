package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.Account
import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import io.github.lookoutldz.bilifollower.entity.Setting
import io.github.lookoutldz.bilifollower.entity.Video
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@SpringBootTest
class SchemaTest @Autowired constructor(
	private val accounts: AccountRepository,
	private val followers: FollowerRepository,
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
	private val pending: PendingUnfollowRepository,
	private val settings: SettingRepository,
	private val jdbc: JdbcTemplate,
) {

	private val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)

	private fun follower(mid: Long) = Follower(
		mid = mid, uname = "u$mid", face = "f", sign = "s", officialDesc = null, officialType = -1,
		vipStatus = 1, isMutual = true, followedAt = now, isDeactivated = false,
		lastUploadAt = null, uploadsCheckedAt = null, syncedAt = now, quietSince = null,
	)

	@Test
	fun connectionUsesWalAndForeignKeys() {
		assertEquals("wal", jdbc.queryForObject("PRAGMA journal_mode", String::class.java))
		assertEquals(1, jdbc.queryForObject("PRAGMA foreign_keys", Int::class.java))
	}

	@Test
	fun savesAndLoadsEachEntity() {
		accounts.save(Account(mid = 7, uname = "me", face = "x", cookies = """{"SESSDATA":"a"}"""))
		assertEquals("""{"SESSDATA":"a"}""", accounts.findById(1).get().cookies)

		followers.save(follower(100))
		val loaded = followers.findById(100).get()
		assertEquals("u100", loaded.uname)
		assertEquals(now, loaded.followedAt)
		assertNull(loaded.lastUploadAt)
		assertEquals(true, loaded.isMutual)

		groups.save(FollowGroup(tagId = 5, name = "g", count = 1, isSpecial = false))
		assertEquals("g", groups.findById(5).get().name)

		followerGroups.save(FollowerGroup(mid = 100, tagId = 5))
		assertEquals(1, followerGroups.findByMidIn(listOf(100)).size)

		videos.save(Video("BV1", 100, "t", "c", now, 60, VideoSource.FEED))
		videos.save(Video("BV2", 100, "t2", "c", now.plusSeconds(5), 61, VideoSource.UPLOADS))
		assertEquals(listOf("BV2", "BV1"), videos.findTop3ByMidOrderByPubAtDesc(100).map { it.bvid })
		assertEquals(VideoSource.UPLOADS, videos.findById("BV2").get().source)

		pending.save(PendingUnfollow(100, now, "note"))
		assertEquals("note", pending.findById(100).get().note)

		settings.save(Setting("k", "v"))
		assertEquals("v", settings.findById("k").get().value)

		followerGroups.deleteByTagId(5)
		assertEquals(0, followerGroups.findByMidIn(listOf(100)).size)
		followerGroups.save(FollowerGroup(mid = 100, tagId = 5))
		groups.deleteById(5)
		groups.flush()
		assertEquals(0, followerGroups.findByMidIn(listOf(100)).size, "cascade on tag delete")
		assertNotNull(followers.findById(100).orElse(null))
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-schema-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
		}
	}
}
