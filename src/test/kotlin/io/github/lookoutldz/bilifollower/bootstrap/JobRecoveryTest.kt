package io.github.lookoutldz.bilifollower.bootstrap

import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.time.Instant
import kotlin.test.assertEquals

@SpringBootTest
class JobRecoveryTest @Autowired constructor(
	private val recovery: JobRecovery,
	private val jobs: JobRepository,
) {

	private fun save(status: JobStatus, cursor: String?) = requireNotNull(
		jobs.save(
			Job(
				id = null, type = JobType.SYNC_FEED, status = status, pace = Pace.NORMAL, params = "{}",
				cursor = cursor, total = null, done = 2, failed = 0, message = null, createdAt = Instant.now(),
				startedAt = Instant.now(), finishedAt = null, updatedAt = Instant.now(),
			),
		).id,
	)

	@Test
	fun requeuesRunningKeepsCooldownAndIsRepeatable() {
		jobs.deleteAll()
		val running = save(JobStatus.RUNNING, "c1")
		val cooling = save(JobStatus.COOLDOWN, "c2")
		val done = save(JobStatus.DONE, null)

		recovery.run(DefaultApplicationArguments())
		recovery.run(DefaultApplicationArguments())

		val requeued = jobs.findById(running).get()
		assertEquals(JobStatus.QUEUED, requeued.status)
		assertEquals("c1", requeued.cursor)
		assertEquals(2, requeued.done)
		assertEquals(JobStatus.COOLDOWN, jobs.findById(cooling).get().status)
		assertEquals(JobStatus.DONE, jobs.findById(done).get().status)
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
