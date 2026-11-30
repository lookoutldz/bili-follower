package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.dto.FollowerQuery
import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import io.github.lookoutldz.bilifollower.entity.Video
import io.github.lookoutldz.bilifollower.enumeration.FollowerScope
import io.github.lookoutldz.bilifollower.enumeration.FollowerSort
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@SpringBootTest
class FollowerQueryServiceTest @Autowired constructor(
	private val service: FollowerQueryService,
	private val followers: FollowerRepository,
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
	private val pending: PendingUnfollowRepository,
) {

	private val now = Instant.now()

	@BeforeEach
	fun reset() {
		followerGroups.deleteAllInBatch()
		videos.deleteAll()
		pending.deleteAll()
		followers.deleteAllInBatch()
		groups.deleteAllInBatch()
		groups.saveAll(
			listOf(FollowGroup(0, "默认分组", 0, true), FollowGroup(-10, "特别关注", 0, true), FollowGroup(12, "游戏", 0, false)),
		)
	}

	private fun follower(
		mid: Long, uname: String = "u$mid", sign: String = "", mutual: Boolean = false, deactivated: Boolean = false,
		officialType: Int = -1, followedAt: Instant? = null, lastUploadAt: Instant? = null, quietSince: Instant? = null,
	) = followers.save(
		Follower(
			mid = mid, uname = uname, face = "", sign = sign, officialDesc = null, officialType = officialType, vipStatus = 0,
			isMutual = mutual, followedAt = followedAt, isDeactivated = deactivated, lastUploadAt = lastUploadAt,
			uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = quietSince,
		),
	)

	private fun relate(mid: Long, vararg tags: Long) = followerGroups.saveAll(tags.map { FollowerGroup(mid, it) })

	private fun mids(query: FollowerQuery) = service.query(query).items.map { it.mid }

	@Test
	fun scopesCountCorrectly() {
		follower(1); follower(2); follower(3); follower(4, deactivated = true); follower(5)
		relate(1, 12)
		relate(2, -10)
		relate(3, 12, -10)
		pending.save(PendingUnfollow(5, now, null))

		assertEquals(5L, service.query(FollowerQuery()).total)
		assertEquals(listOf(2L, 4L, 5L), mids(FollowerQuery(scope = FollowerScope.UNGROUPED)).sorted())
		assertEquals(listOf(1L, 3L), mids(FollowerQuery(scope = FollowerScope.GROUP, tagId = 12)).sorted())
		assertEquals(listOf(2L, 3L), mids(FollowerQuery(scope = FollowerScope.GROUP, tagId = -10)).sorted())
		assertEquals(listOf(4L), mids(FollowerQuery(scope = FollowerScope.DEACTIVATED)))
		assertEquals(listOf(5L), mids(FollowerQuery(scope = FollowerScope.PENDING)))
	}

	@Test
	fun cardFlags() {
		follower(1); follower(2)
		relate(1, 12, -10)
		pending.save(PendingUnfollow(2, now, null))
		val cards = service.query(FollowerQuery()).items.associateBy { it.mid }
		assertTrue(cards.getValue(1).isSpecial)
		assertEquals(listOf(-10L, 12L), cards.getValue(1).tagIds)
		assertFalse(cards.getValue(1).isPending)
		assertTrue(cards.getValue(2).isPending)
		assertFalse(cards.getValue(2).isSpecial)
	}

	@Test
	fun qMatchesNameOrSignCaseInsensitively() {
		follower(1, uname = "Alice"); follower(2, sign = "I love Kotlin"); follower(3)
		assertEquals(listOf(1L), mids(FollowerQuery(q = " alice ")))
		assertEquals(listOf(2L), mids(FollowerQuery(q = "KOTLIN")))
		assertEquals(3, mids(FollowerQuery(q = "  ")).size)
	}

	@Test
	fun mutualAndVerifiedFilters() {
		follower(1, mutual = true, officialType = 0); follower(2); follower(3, officialType = 1)
		assertEquals(listOf(1L), mids(FollowerQuery(mutual = true)))
		assertEquals(listOf(1L, 3L), mids(FollowerQuery(verified = true)).sorted())
		assertEquals(listOf(2L), mids(FollowerQuery(verified = false)))
	}

	@Test
	fun inactiveMonthsExcludesUnknownAndRecent() {
		follower(1, lastUploadAt = now.minus(400, ChronoUnit.DAYS))
		follower(2, lastUploadAt = now.minus(10, ChronoUnit.DAYS))
		follower(3, lastUploadAt = null)
		assertEquals(listOf(1L), mids(FollowerQuery(inactiveMonths = 6)))
	}

	@Test
	fun inactiveMonthsCountsConfirmedQuietPeople() {
		follower(1, quietSince = now.minus(400, ChronoUnit.DAYS)) // quiet since long ago: inactive
		follower(2, quietSince = now.minus(10, ChronoUnit.DAYS)) // quiet only recently: not inactive
		follower(3) // unknown
		follower(4, lastUploadAt = now.minus(10, ChronoUnit.DAYS), quietSince = now.minus(400, ChronoUnit.DAYS)) // uploads win
		assertEquals(listOf(1L), mids(FollowerQuery(inactiveMonths = 6)))
	}

	@Test
	fun lastUploadDescPutsKnownUploadsFirstThenQuietOnlyThenUnknown() {
		follower(1)
		follower(2, quietSince = now.minus(5, ChronoUnit.DAYS))
		follower(3, lastUploadAt = now.minus(30, ChronoUnit.DAYS))
		follower(4, quietSince = now.minus(50, ChronoUnit.DAYS))
		follower(5, lastUploadAt = now.minus(300, ChronoUnit.DAYS), quietSince = now.minus(2, ChronoUnit.DAYS))
		assertEquals(listOf(3L, 5L, 2L, 4L, 1L), mids(FollowerQuery(sort = FollowerSort.LAST_UPLOAD_DESC)))
	}

	@Test
	fun cardsExposeQuietSince() {
		val since = now.minus(5, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MILLIS)
		follower(1, quietSince = since)
		assertEquals(since, service.get(1).quietSince)
	}

	@Test
	fun lastUploadDescPutsNullLast() {
		follower(1, lastUploadAt = null)
		follower(2, lastUploadAt = now.minus(30, ChronoUnit.DAYS))
		follower(3, lastUploadAt = now.minus(2, ChronoUnit.DAYS))
		assertEquals(listOf(3L, 2L, 1L), mids(FollowerQuery(sort = FollowerSort.LAST_UPLOAD_DESC)))
	}

	@Test
	fun otherSortsAndStableTies() {
		follower(3, uname = "b", followedAt = now); follower(1, uname = "B", followedAt = now)
		follower(2, uname = "a", followedAt = now.minusSeconds(5))
		assertEquals(listOf(1L, 3L, 2L), mids(FollowerQuery(sort = FollowerSort.FOLLOWED_DESC)))
		assertEquals(listOf(2L, 1L, 3L), mids(FollowerQuery(sort = FollowerSort.FOLLOWED_ASC)))
		assertEquals(listOf(2L, 1L, 3L), mids(FollowerQuery(sort = FollowerSort.NAME_ASC)))
	}

	@Test
	fun paging() {
		(1L..5L).forEach { follower(it) }
		val page = service.query(FollowerQuery(sort = FollowerSort.NAME_ASC, page = 2, size = 2))
		assertEquals(listOf(3L, 4L), page.items.map { it.mid })
		assertEquals(5L, page.total)
		assertEquals(2, page.page)
		assertEquals(2, page.size)
		assertTrue(service.query(FollowerQuery(page = 9, size = 2)).items.isEmpty())
	}

	@Test
	fun invalidQueriesAreRejected() {
		assertFailsWith<BadRequestException> { service.query(FollowerQuery(size = 500)) }
		assertFailsWith<BadRequestException> { service.query(FollowerQuery(size = 0)) }
		assertFailsWith<BadRequestException> { service.query(FollowerQuery(page = 0)) }
		assertFailsWith<BadRequestException> { service.query(FollowerQuery(scope = FollowerScope.GROUP)) }
	}

	@Test
	fun recentVideosAreLatestThreeAndDetailHasMore() {
		follower(1); follower(2)
		(1..5).forEach { i -> video("a$i", 1, now.minus(i.toLong(), ChronoUnit.DAYS)) }
		video("b1", 2, now)
		val card = service.query(FollowerQuery()).items.first { it.mid == 1L }
		assertEquals(listOf("a1", "a2", "a3"), card.recentVideos.map { it.bvid })
		assertEquals(listOf("b1"), service.query(FollowerQuery()).items.first { it.mid == 2L }.recentVideos.map { it.bvid })
		assertEquals(5, service.get(1).recentVideos.size)
	}

	@Test
	fun unknownFollowerDetailIs400() {
		assertFailsWith<BadRequestException> { service.get(99) }
	}

	private fun video(bvid: String, mid: Long, pubAt: Instant) =
		videos.save(Video(bvid, mid, "t$bvid", "", pubAt, 10, VideoSource.UPLOADS))

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
		}
	}
}
