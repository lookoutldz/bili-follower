package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.component.bilibili.NavWbiKeyProvider
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import io.github.lookoutldz.bilifollower.support.Fixtures
import io.github.lookoutldz.bilifollower.support.MockBilibiliConfig
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@SpringBootTest
@Import(MockBilibiliConfig::class, UploadsServiceTest.FixedClockConfig::class)
class UploadsServiceTest @Autowired constructor(
	private val service: UploadsService,
	private val server: MockRestServiceServer,
	private val store: CredentialStore,
	private val followers: FollowerRepository,
	private val videos: VideoRepository,
	private val gate: BilibiliGate,
	private val keys: NavWbiKeyProvider,
) {

	@TestConfiguration
	class FixedClockConfig {
		@Bean
		@Primary
		fun fixedClock(): Clock = Clock.fixed(NOW, ZoneOffset.UTC)
	}

	private fun json(name: String) = withSuccess(Fixtures.load(name), MediaType.APPLICATION_JSON)

	@BeforeEach
	fun reset() {
		server.reset()
		gate.resumeManually()
		keys.invalidate()
		videos.deleteAll()
		followers.deleteAll()
		store.clear()
		store.save(mapOf("SESSDATA" to "s", "bili_jct" to "j"))
	}

	private fun follower(
		mid: Long, followedAt: Instant? = null, lastUploadAt: Instant? = null, quietSince: Instant? = null,
		checkedAt: Instant? = null,
	) = followers.save(
		Follower(
			mid = mid, uname = "u$mid", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
			isMutual = false, followedAt = followedAt, isDeactivated = false, lastUploadAt = lastUploadAt,
			uploadsCheckedAt = checkedAt, syncedAt = Instant.EPOCH, quietSince = quietSince,
		),
	)

	private fun expectNavThen(arc: String) {
		server.expect(requestTo(org.hamcrest.Matchers.containsString("web-interface/nav"))).andRespond(json("nav_wbi.json"))
		server.expect(requestTo(org.hamcrest.Matchers.containsString("arc/search"))).andRespond(json(arc))
	}

	@Test
	fun `refresh saves the videos as UPLOADS and updates the timestamps`() {
		follower(1001)
		expectNavThen("arc_search.json")

		val card = service.refresh(1001)

		server.verify()
		assertEquals(3, videos.findAll().size)
		assertEquals(setOf(VideoSource.UPLOADS), videos.findAll().map { it.source }.toSet())
		assertEquals(Instant.ofEpochSecond(1760200000), card.lastUploadAt)
		assertNull(card.quietSince)
		assertEquals(listOf("BV1uploadaaa1", "BV1uploadbbb2", "BV1uploadccc3"), card.recentVideos.map { it.bvid })
		assertEquals(NOW, followers.findById(1001).get().uploadsCheckedAt)
		assertEquals("https://i0.hdslb.com/a.jpg", videos.findById("BV1uploadaaa1").get().cover)
		assertEquals(754, videos.findById("BV1uploadaaa1").get().duration)
	}

	@Test
	fun `refresh with no videos sets quietSince to followedAt`() {
		val followedAt = Instant.parse("2025-03-01T00:00:00Z")
		follower(1001, followedAt = followedAt)
		follower(1002, followedAt = null)
		expectNavThen("arc_search_empty.json")
		server.expect(requestTo(org.hamcrest.Matchers.containsString("arc/search"))).andRespond(json("arc_search_empty.json"))

		val card = service.refresh(1001)
		service.refresh(1002)

		assertEquals(followedAt, card.quietSince)
		assertNull(card.lastUploadAt)
		assertEquals(followedAt, followers.findById(1001).get().quietSince)
		assertEquals(Instant.EPOCH, followers.findById(1002).get().quietSince)
		assertEquals(NOW, followers.findById(1001).get().uploadsCheckedAt)
	}

	@Test
	fun `unknown mid is rejected before any request`() {
		assertFailsWith<BadRequestException> { service.refresh(424242) }
		server.verify() // no expectations, and no request was made
	}

	@Test
	fun `default targets are people without a known upload not checked within 30 days`() {
		follower(1) // unknown, never checked
		follower(2, checkedAt = NOW.minus(31, ChronoUnit.DAYS)) // unknown, stale check
		follower(3, checkedAt = NOW.minus(29, ChronoUnit.DAYS)) // unknown, recently checked
		follower(4, lastUploadAt = NOW) // known upload
		follower(5, quietSince = NOW) // quiet only inferred from the feed, never checked
		follower(6, quietSince = NOW, checkedAt = NOW.minus(10, ChronoUnit.DAYS)) // confirmed quiet by a recent check

		assertEquals(listOf(1L, 2L, 5L), service.defaultTargets().sorted())
	}

	companion object {
		private val NOW: Instant = Instant.parse("2026-11-30T00:00:00Z")
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
			registry.add("bili-follower.gate.min-interval") { "0s" }
		}
	}
}
