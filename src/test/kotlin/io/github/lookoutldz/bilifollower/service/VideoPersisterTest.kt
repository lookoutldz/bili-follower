package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.FeedVideo
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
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
import kotlin.test.assertNull

@SpringBootTest
class VideoPersisterTest @Autowired constructor(
	private val persister: VideoPersister,
	private val followers: FollowerRepository,
	private val videos: VideoRepository,
) {

	private val base = Instant.parse("2026-01-01T00:00:00Z")

	@BeforeEach
	fun reset() {
		videos.deleteAll()
		followers.deleteAll()
	}

	private fun follower(mid: Long, lastUploadAt: Instant? = null, quietSince: Instant? = null) = followers.save(
		Follower(
			mid = mid, uname = "u$mid", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
			isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = lastUploadAt,
			uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = quietSince,
		),
	)

	private fun video(mid: Long, n: Int, title: String = "t$n") =
		FeedVideo(mid, "BV$mid-$n", title, "c$n", base.plusSeconds(n * 100L), 60)

	@Test
	fun `keeps only the newest five per mid`() {
		follower(1)
		persister.saveVideos((1..7).map { video(1, it) }, VideoSource.FEED)

		val kept = videos.findByMidIn(listOf(1)).map { it.bvid }.toSet()
		assertEquals((3..7).map { "BV1-$it" }.toSet(), kept)
	}

	@Test
	fun `the limit counts across sources`() {
		follower(1)
		persister.saveVideos((1..4).map { video(1, it) }, VideoSource.UPLOADS)
		persister.saveVideos((5..6).map { video(1, it) }, VideoSource.FEED)

		val kept = videos.findByMidIn(listOf(1)).associate { it.bvid to it.source }
		assertEquals(5, kept.size)
		assertEquals(null, kept["BV1-1"])
		assertEquals(VideoSource.UPLOADS, kept["BV1-2"])
		assertEquals(VideoSource.FEED, kept["BV1-6"])
	}

	@Test
	fun `same bvid updates in place and keeps its source`() {
		follower(1)
		persister.saveVideos(listOf(video(1, 1)), VideoSource.UPLOADS)
		persister.saveVideos(listOf(video(1, 1, title = "renamed")), VideoSource.FEED)

		val v = videos.findById("BV1-1").get()
		assertEquals("renamed", v.title)
		assertEquals(VideoSource.UPLOADS, v.source)
		assertEquals(1, videos.count())
	}

	@Test
	fun `lastUploadAt only moves forward`() {
		follower(1)
		persister.saveVideos(listOf(video(1, 5), video(1, 3)), VideoSource.FEED)
		assertEquals(base.plusSeconds(500), followers.findById(1).get().lastUploadAt)

		persister.saveVideos(listOf(video(1, 2)), VideoSource.FEED)
		assertEquals(base.plusSeconds(500), followers.findById(1).get().lastUploadAt)

		persister.saveVideos(listOf(video(1, 9)), VideoSource.FEED)
		assertEquals(base.plusSeconds(900), followers.findById(1).get().lastUploadAt)
	}

	@Test
	fun `ignores mids that are not followers`() {
		follower(1)
		persister.saveVideos(listOf(video(1, 1), video(2, 1)), VideoSource.FEED)

		assertEquals(listOf("BV1-1"), videos.findAll().map { it.bvid })
	}

	@Test
	fun `saving a newer upload does not touch quietSince`() {
		val quiet = base.minusSeconds(1000)
		follower(1, quietSince = quiet)
		persister.saveVideos(listOf(video(1, 1)), VideoSource.FEED)

		assertEquals(quiet, followers.findById(1).get().quietSince)
	}

	@Test
	fun `markQuietSince only affects unseen followers and keeps an earlier value`() {
		val cutoff = base
		follower(1) // seen
		follower(2) // unseen, no upload known
		follower(3, quietSince = cutoff.minusSeconds(5000)) // unseen, earlier quietSince kept
		follower(4, quietSince = cutoff.plusSeconds(5000)) // unseen, later quietSince lowered to cutoff
		follower(5, lastUploadAt = cutoff.plusSeconds(10)) // unseen but known recent upload
		follower(6, lastUploadAt = cutoff.minusSeconds(10)) // unseen, upload before cutoff

		persister.markQuietSince(cutoff, setOf(1))

		fun quiet(mid: Long) = followers.findById(mid).get().quietSince
		assertNull(quiet(1))
		assertEquals(cutoff, quiet(2))
		assertEquals(cutoff.minusSeconds(5000), quiet(3))
		assertEquals(cutoff, quiet(4))
		assertNull(quiet(5))
		assertEquals(cutoff, quiet(6))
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
