package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@SpringBootTest
class JobServiceTest @Autowired constructor(
	private val jobs: JobRepository,
	private val persister: JobPersister,
	private val runner: JobRunner,
	private val gate: BilibiliGate,
	private val clock: Clock,
) {

	private val prepared = mutableListOf<String>()
	private val events = mutableListOf<JobResponse>()

	private val handler = object : JobHandler {
		override val type = JobType.SYNC_FEED

		override fun prepare(params: String): Prepared {
			if ("bad" in params) throw BadRequestException("参数不对")
			prepared += params
			return Prepared(total = 2, cursor = "c0", message = "准备好了")
		}

		override fun step(ctx: JobContext): StepOutcome = StepOutcome.Finished()
	}

	private val service = JobService(persister, listOf(handler), runner, gate, { events += it }, clock)

	private fun save(status: JobStatus, type: JobType = JobType.SYNC_FEED, createdAt: Instant = Instant.now()) =
		requireNotNull(
			jobs.save(
				Job(
					id = null, type = type, status = status, pace = Pace.NORMAL, params = "{}", cursor = null,
					total = null, done = 0, failed = 0, message = null, createdAt = createdAt, startedAt = null,
					finishedAt = null, updatedAt = createdAt,
				),
			).id,
		)

	@BeforeEach
	fun clean() {
		jobs.deleteAll()
	}

	@AfterEach
	fun resetGate() {
		gate.resumeManually()
	}

	@Test
	fun createStoresQueuedJobFromPrepare() {
		val created = service.create(JobType.SYNC_FEED, Pace.NIGHT, """{"a":1}""")

		assertEquals(JobStatus.QUEUED, created.status)
		assertEquals(Pace.NIGHT, created.pace)
		assertEquals(2, created.total)
		assertEquals(0, created.done)
		assertEquals("准备好了", created.message)
		assertNull(created.startedAt)
		val stored = jobs.findById(created.id).get()
		assertEquals("""{"a":1}""", stored.params)
		assertEquals("c0", stored.cursor)
		assertEquals(listOf("""{"a":1}"""), prepared)
		assertEquals(listOf(created), events)
	}

	@Test
	fun duplicateUnfinishedTypeIsRejected() {
		val first = service.create(JobType.SYNC_FEED, Pace.NORMAL, "{}")

		val e = assertFailsWith<BadRequestException> { service.create(JobType.SYNC_FEED, Pace.NORMAL, "{}") }

		assertEquals("已有同类任务未完成", e.message)
		assertEquals(1, jobs.count())
		service.cancel(first.id)
		assertEquals(JobStatus.QUEUED, service.create(JobType.SYNC_FEED, Pace.NORMAL, "{}").status)
	}

	@Test
	fun everyUnfinishedStatusBlocksANewJobOfTheSameType() {
		for (status in listOf(JobStatus.RUNNING, JobStatus.COOLDOWN, JobStatus.PAUSED, JobStatus.STOPPED_RISK)) {
			jobs.deleteAll()
			val id = save(status)
			assertEquals(id, service.activeOrQueued(JobType.SYNC_FEED)?.id)
			assertFailsWith<BadRequestException>(status.name) { service.create(JobType.SYNC_FEED, Pace.NORMAL, "{}") }
		}
		jobs.deleteAll()
		save(JobStatus.DONE)
		save(JobStatus.RUNNING, type = JobType.UNFOLLOW)
		assertNull(service.activeOrQueued(JobType.SYNC_FEED))
	}

	@Test
	fun prepareRejectionStoresNothing() {
		val e = assertFailsWith<BadRequestException> { service.create(JobType.SYNC_FEED, Pace.NORMAL, """{"bad":1}""") }

		assertEquals("参数不对", e.message)
		assertEquals(0, jobs.count())
	}

	@Test
	fun typeWithoutHandlerIsRejected() {
		val e = assertFailsWith<BadRequestException> { service.create(JobType.UNFOLLOW, Pace.NORMAL, "{}") }

		assertEquals("暂不支持该任务类型", e.message)
		assertEquals(0, jobs.count())
	}

	@Test
	fun listsNewestFirstWithCooldownEnd() {
		val older = save(JobStatus.DONE, createdAt = Instant.parse("2026-01-01T00:00:00Z"))
		val cooling = save(JobStatus.COOLDOWN, createdAt = Instant.parse("2026-01-02T00:00:00Z"))
		assertFailsWith<RiskControlException> { gate.execute<Unit> { throw RiskControlException(-412) } }

		val list = service.list()

		assertEquals(listOf(cooling, older), list.map { it.id })
		assertEquals(gate.status().cooldownUntil, assertNotNull(list[0].cooldownUntil))
		assertNull(list[1].cooldownUntil)
	}

	@Test
	fun pauseResumeCancelOfAJobTheRunnerIsNotRunning() {
		val id = service.create(JobType.SYNC_FEED, Pace.NORMAL, "{}").id

		assertEquals(JobStatus.PAUSED, service.pause(id).status)
		assertEquals("当前状态不能暂停", assertFailsWith<BadRequestException> { service.pause(id) }.message)
		assertEquals(JobStatus.QUEUED, service.resume(id).status)
		assertEquals("当前状态不能继续", assertFailsWith<BadRequestException> { service.resume(id) }.message)
		val cancelled = service.cancel(id)
		assertEquals(JobStatus.CANCELLED, cancelled.status)
		assertNotNull(cancelled.finishedAt)
		assertEquals("任务不存在", assertFailsWith<BadRequestException> { service.pause(id + 1000) }.message)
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
