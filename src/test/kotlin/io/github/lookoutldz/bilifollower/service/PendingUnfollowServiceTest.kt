package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import io.github.lookoutldz.bilifollower.exception.BadRequestException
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
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@SpringBootTest
class PendingUnfollowServiceTest @Autowired constructor(
	private val service: PendingUnfollowService,
	private val followers: FollowerRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
	private val pending: PendingUnfollowRepository,
) {

	@BeforeEach
	fun reset() {
		followerGroups.deleteAllInBatch()
		videos.deleteAll()
		pending.deleteAll()
		followers.deleteAllInBatch()
		followers.saveAll((1L..3L).map {
			Follower(it, "u$it", "", "", null, -1, 0, false, null, false, null, null, Instant.EPOCH, null)
		})
	}

	@Test
	fun addIsIdempotentAndKeepsExistingRows() {
		pending.save(PendingUnfollow(1, Instant.parse("2020-01-01T00:00:00Z"), "keep"))

		service.add(listOf(1, 2, 2))
		service.add(listOf(2))

		assertEquals(2, pending.count())
		val first = pending.findById(1).get()
		assertEquals(Instant.parse("2020-01-01T00:00:00Z"), first.addedAt)
		assertEquals("keep", first.note)
	}

	@Test
	fun addUnknownFollowerWritesNothing() {
		assertFailsWith<BadRequestException> { service.add(listOf(1, 99)) }
		assertEquals(0, pending.count())
	}

	@Test
	fun removeMissingMidIsFine() {
		pending.save(PendingUnfollow(1, Instant.EPOCH, null))
		service.remove(listOf(1, 99))
		assertEquals(0, pending.count())
	}

	@Test
	fun listIsNewestFirstWithPendingFlag() {
		pending.save(PendingUnfollow(1, Instant.parse("2024-01-01T00:00:00Z"), null))
		pending.save(PendingUnfollow(2, Instant.parse("2025-01-01T00:00:00Z"), null))

		val cards = service.list()

		assertEquals(listOf(2L, 1L), cards.map { it.mid })
		assertTrue(cards.all { it.isPending })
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
