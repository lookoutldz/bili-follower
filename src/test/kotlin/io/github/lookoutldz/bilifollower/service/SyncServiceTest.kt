package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import io.github.lookoutldz.bilifollower.entity.Video
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.repository.AccountRepository
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.repository.SettingRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import io.github.lookoutldz.bilifollower.support.Fixtures
import io.github.lookoutldz.bilifollower.support.MockBilibiliConfig
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.nio.file.Files
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
@Import(MockBilibiliConfig::class)
class SyncServiceTest @Autowired constructor(
	private val sync: SyncService,
	private val server: MockRestServiceServer,
	private val store: CredentialStore,
	private val accounts: AccountRepository,
	private val followers: FollowerRepository,
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
	private val pending: PendingUnfollowRepository,
	private val settings: SettingRepository,
) {

	private fun json(name: String) = withSuccess(Fixtures.load(name), MediaType.APPLICATION_JSON)

	@BeforeEach
	fun reset() {
		server.reset()
		followerGroups.deleteAll()
		videos.deleteAll()
		pending.deleteAll()
		followers.deleteAll()
		groups.deleteAll()
		settings.deleteAll()
		store.clear()
		store.save(mapOf("SESSDATA" to "s", "bili_jct" to "j"))
		accounts.save(accounts.findById(1).get().also { it.mid = 12345 })
	}

	private fun expectRemote() {
		server.expect(requestTo("https://api.bilibili.com/x/relation/tags")).andRespond(json("tags.json"))
		server.expect(requestTo("https://api.bilibili.com/x/relation/followings?vmid=12345&pn=1&ps=50&order=desc"))
			.andRespond(json("followings_page1.json"))
		server.expect(requestTo("https://api.bilibili.com/x/relation/followings?vmid=12345&pn=2&ps=50&order=desc"))
			.andRespond(json("followings_page2.json"))
	}

	private fun seedStale() {
		groups.save(FollowGroup(tagId = 999, name = "stale", count = 1, isSpecial = false))
		followers.save(
			Follower(
				mid = 5, uname = "gone", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
				isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
				uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = null,
			),
		)
		followerGroups.save(FollowerGroup(mid = 5, tagId = 999))
		videos.save(Video("BV1gone", 5, "t", "c", Instant.EPOCH, 10, VideoSource.FEED))
		pending.save(PendingUnfollow(5, Instant.EPOCH, null))
	}

	@Test
	fun syncsFollowersGroupsAndRelations() {
		seedStale()
		expectRemote()

		val result = sync.syncFollowings()

		server.verify()
		assertEquals(60, result.followers)
		assertEquals(3, result.groups)
		assertEquals(1, result.removed)
		assertEquals(60L, followers.count())
		assertEquals(3L, groups.count())
		assertTrue(groups.findById(0).get().isSpecial)
		assertTrue(groups.findById(-10).get().isSpecial)
		assertFalse(groups.findById(12).get().isSpecial)
		assertEquals("游戏", groups.findById(12).get().name)

		val rel = followerGroups.findByMidIn(listOf(1000L, 1001L, 1002L))
		assertEquals(setOf(1000L to 12L, 1000L to -10L, 1001L to 12L), rel.map { it.mid to it.tagId }.toSet())

		assertTrue(followers.findById(1000).get().isMutual)
		assertFalse(followers.findById(1001).get().isMutual)
		assertEquals(Instant.ofEpochSecond(1700000000), followers.findById(1000).get().followedAt)

		val noSign = followers.findById(1003).get()
		assertEquals("", noSign.sign)
		assertEquals("", noSign.face)
		assertNull(noSign.officialDesc)
		assertEquals(-1, noSign.officialType)

		assertTrue(followers.findById(1050).get().isDeactivated)
		assertFalse(followers.findById(1051).get().isDeactivated)

		assertTrue(videos.findAll().isEmpty())
		assertTrue(pending.findAll().isEmpty())
		assertTrue(followerGroups.findByMidIn(listOf(5L)).isEmpty())
		assertTrue(groups.findById(999).isEmpty)
	}

	@Test
	fun resyncKeepsVideosAndPendingOfStillFollowedAndRebuildsRelations() {
		expectRemote()
		sync.syncFollowings()
		videos.save(Video("BV1keep", 1000, "t", "c", Instant.EPOCH, 10, VideoSource.FEED))
		pending.save(PendingUnfollow(1000, Instant.EPOCH, "n"))
		followerGroups.save(FollowerGroup(mid = 1002, tagId = 12))
		server.reset()
		expectRemote()

		val result = sync.syncFollowings()

		assertEquals(0, result.removed)
		assertEquals(1, videos.count())
		assertEquals(1, pending.count())
		assertTrue(followerGroups.findByMidIn(listOf(1002L)).isEmpty())
		assertEquals(3, followerGroups.count())
	}

	@Test
	fun incompletePagingKeepsLocalData() {
		seedStale()
		server.expect(requestTo("https://api.bilibili.com/x/relation/tags")).andRespond(json("tags.json"))
		server.expect(requestTo("https://api.bilibili.com/x/relation/followings?vmid=12345&pn=1&ps=50&order=desc"))
			.andRespond(json("followings_page1.json"))
		server.expect(requestTo("https://api.bilibili.com/x/relation/followings?vmid=12345&pn=2&ps=50&order=desc"))
			.andRespond(json("followings_page2_short.json"))

		val result = sync.syncFollowings()

		assertTrue(result.incomplete)
		assertEquals(0, result.removed)
		assertEquals(55, result.followers)
		assertTrue(followers.findById(5).isPresent)
		assertEquals(1, videos.count())
		assertEquals(1, pending.count())
		assertEquals(56L, followers.count())
		assertEquals(3, followerGroups.findByMidIn(listOf(1000L, 1001L)).size)
		assertTrue(followerGroups.findByMidIn(listOf(5L)).isEmpty())
	}

	@Test
	fun successfulSyncRecordsLastSyncedAt() {
		assertNull(sync.status().lastSyncedAt)
		val before = Instant.now()
		expectRemote()

		sync.syncFollowings()

		val stored = Instant.parse(settings.findById("last_synced_at").get().value)
		assertTrue(!stored.isBefore(before.minusSeconds(1)) && !stored.isAfter(Instant.now()))
		assertEquals(stored, sync.status().lastSyncedAt)
	}

	private fun followingsUrl(page: Int) =
		"https://api.bilibili.com/x/relation/followings?vmid=12345&pn=$page&ps=50&order=desc"

	/** A followings page with [count] users starting at mid [firstMid], reporting [total]. */
	private fun page(firstMid: Long, count: Int, total: Int): String {
		val list = (0 until count).joinToString(",") { i ->
			"""{"mid":${firstMid + i},"attribute":2,"mtime":1700000000,"tag":null,"uname":"u${firstMid + i}","face":"","sign":""}"""
		}
		return """{"code":0,"message":"0","data":{"list":[$list],"total":$total}}"""
	}

	private fun expectPage(page: Int, body: String) {
		server.expect(requestTo(followingsUrl(page))).andRespond(withSuccess(body, MediaType.APPLICATION_JSON))
	}

	@Test
	fun exactMultipleOfPageSizeTerminatesOnEmptyPageAndIsComplete() {
		seedStale()
		server.expect(requestTo("https://api.bilibili.com/x/relation/tags")).andRespond(json("tags.json"))
		expectPage(1, page(10_000, 50, 100))
		expectPage(2, page(10_050, 50, 100))
		expectPage(3, page(0, 0, 100))

		val result = sync.syncFollowings()

		server.verify()
		assertFalse(result.incomplete)
		assertEquals(100, result.followers)
		assertEquals(1, result.removed)
	}

	@Test
	fun endlessFullPagesStopAtBoundAndAreIncomplete() {
		seedStale()
		server.expect(requestTo("https://api.bilibili.com/x/relation/tags")).andRespond(json("tags.json"))
		// total 60 allows ceil(60 / 50) + 1 = 3 pages; every page is full, so paging never ends by itself.
		expectPage(1, page(10_000, 50, 60))
		expectPage(2, page(10_050, 50, 60))
		expectPage(3, page(10_100, 50, 60))

		val result = sync.syncFollowings()

		server.verify()
		assertTrue(result.incomplete)
		assertEquals(0, result.removed)
		assertTrue(followers.findById(5).isPresent)
	}

	@Test
	fun emptyFetchWithLocalDataIsIncomplete() {
		seedStale()
		server.expect(requestTo("https://api.bilibili.com/x/relation/tags")).andRespond(json("tags.json"))
		expectPage(1, page(0, 0, 0))

		val result = sync.syncFollowings()

		server.verify()
		assertTrue(result.incomplete)
		assertEquals(0, result.removed)
		assertTrue(followers.findById(5).isPresent)
		assertEquals(1, videos.count())
		assertEquals(1, pending.count())
	}

	@Test
	fun emptyFetchWithoutLocalDataIsComplete() {
		server.expect(requestTo("https://api.bilibili.com/x/relation/tags")).andRespond(json("tags.json"))
		expectPage(1, page(0, 0, 0))

		val result = sync.syncFollowings()

		assertFalse(result.incomplete)
		assertEquals(0, result.followers)
	}

	@Test
	fun requiresAccount() {
		store.clear()
		assertFailsWith<NotLoggedInException> { sync.syncFollowings() }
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
