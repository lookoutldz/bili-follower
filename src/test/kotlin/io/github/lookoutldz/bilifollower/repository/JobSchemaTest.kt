package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
class JobSchemaTest @Autowired constructor(
	private val jobs: JobRepository,
	private val followers: FollowerRepository,
	private val jdbc: JdbcTemplate,
) {

	private val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)

	@BeforeEach
	fun clean() {
		jobs.deleteAll()
	}

	private fun job(status: JobStatus, createdAt: Instant, type: JobType = JobType.SYNC_FEED) = Job(
		id = null, type = type, status = status, pace = Pace.NORMAL, params = "{}", cursor = null,
		total = null, done = 0, failed = 0, message = null, createdAt = createdAt,
		startedAt = null, finishedAt = null, updatedAt = createdAt,
	)

	private fun follower(mid: Long, quietSince: Instant?) = Follower(
		mid = mid, uname = "u$mid", face = "f", sign = "s", officialDesc = null, officialType = -1,
		vipStatus = 1, isMutual = true, followedAt = now, isDeactivated = false,
		lastUploadAt = null, uploadsCheckedAt = null, syncedAt = now, quietSince = quietSince,
	)

	@Test
	fun savesAndLoadsJobWithEnumsAsStrings() {
		val saved = jobs.save(
			Job(
				id = null, type = JobType.FETCH_UPLOADS, status = JobStatus.COOLDOWN, pace = Pace.NIGHT,
				params = """{"mids":[1]}""", cursor = """{"i":3}""", total = 10, done = 3, failed = 1,
				message = "m", createdAt = now, startedAt = now.plusSeconds(1), finishedAt = null,
				updatedAt = now.plusSeconds(2),
			),
		)
		val loaded = jobs.findById(requireNotNull(saved.id)).get()
		assertEquals(JobType.FETCH_UPLOADS, loaded.type)
		assertEquals(JobStatus.COOLDOWN, loaded.status)
		assertEquals(Pace.NIGHT, loaded.pace)
		assertEquals("""{"i":3}""", loaded.cursor)
		assertEquals(10, loaded.total)
		assertEquals(now.plusSeconds(1), loaded.startedAt)
		assertNull(loaded.finishedAt)
		assertEquals(
			listOf("FETCH_UPLOADS", "COOLDOWN", "NIGHT"),
			jdbc.queryForMap("SELECT type, status, pace FROM job").values.map { it.toString() },
		)
	}

	@Test
	fun findsEarliestQueuedJob() {
		jobs.save(job(JobStatus.QUEUED, now.plusSeconds(10), JobType.UNFOLLOW))
		val earliest = jobs.save(job(JobStatus.QUEUED, now, JobType.SYNC_FEED))
		jobs.save(job(JobStatus.RUNNING, now.minusSeconds(100)))
		assertEquals(earliest.id, jobs.findFirstByStatusOrderByCreatedAtAscIdAsc(JobStatus.QUEUED)?.id)
		assertEquals(2, jobs.findByStatusIn(listOf(JobStatus.QUEUED)).size)
		assertEquals(3, jobs.findTop50ByOrderByCreatedAtDescIdDesc().size)
		assertEquals(JobType.UNFOLLOW, jobs.findTop50ByOrderByCreatedAtDescIdDesc().first().type)
	}

	@Test
	fun statusFlags() {
		assertEquals(setOf(JobStatus.RUNNING, JobStatus.COOLDOWN), JobStatus.entries.filter { it.isActive }.toSet())
		assertEquals(
			setOf(JobStatus.DONE, JobStatus.FAILED, JobStatus.CANCELLED),
			JobStatus.entries.filter { it.isTerminal }.toSet(),
		)
		assertFalse(JobStatus.QUEUED.isActive)
		assertTrue(JobStatus.DONE.isTerminal)
	}

	@Test
	fun followerQuietSinceRoundTrips() {
		followers.save(follower(1, null))
		followers.save(follower(2, now))
		assertNull(followers.findById(1).get().quietSince)
		assertEquals(now, followers.findById(2).get().quietSince)
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-job-schema-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
		}
	}
}
