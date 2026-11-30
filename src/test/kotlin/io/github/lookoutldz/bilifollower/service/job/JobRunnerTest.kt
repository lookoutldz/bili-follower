package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import io.github.lookoutldz.bilifollower.component.bilibili.GateTuning
import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.repository.JobRepository
import io.github.lookoutldz.bilifollower.service.SettingsService
import io.github.lookoutldz.bilifollower.support.TestGates
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
class JobRunnerTest @Autowired constructor(
	private val jobs: JobRepository,
	private val persister: JobPersister,
	private val settings: SettingsService,
) {

	private class MutableClock(@Volatile var now: Instant) : Clock() {
		override fun getZone(): ZoneId = ZoneOffset.UTC
		override fun withZone(zone: ZoneId?): Clock = this
		override fun instant(): Instant = now
	}

	/** Never sleeps: a wait after [wake] returns WOKEN; otherwise it is recorded, advances the clock, runs [onAwait]. */
	private class FakeWaiter(private val clock: MutableClock) : Waiter {
		val waits = mutableListOf<Duration>()
		var wakes = 0
		var onAwait: (Duration) -> Unit = {}
		private var woken = false

		override fun await(timeout: Duration): WakeReason {
			if (woken) {
				woken = false
				return WakeReason.WOKEN
			}
			waits += timeout
			clock.now = clock.now.plus(timeout)
			onAwait(timeout)
			return WakeReason.ELAPSED
		}

		override fun wake() {
			wakes++
			woken = true
		}
	}

	/** Runs [script] for each step and records the cursor every step was called with. */
	private class FakeHandler(
		override val type: JobType = JobType.SYNC_FEED,
		private val script: (JobContext) -> StepOutcome,
	) : JobHandler {
		val cursors = mutableListOf<String?>()

		override fun prepare(params: String) = Prepared(total = 3, cursor = null)

		override fun step(ctx: JobContext): StepOutcome {
			cursors += ctx.cursor
			return script(ctx)
		}
	}

	private val start = Instant.parse("2026-01-01T00:00:00Z")
	private val clock = MutableClock(start)
	private var maxHits = 5
	private val gate = TestGates.gate(clock, tuning = { GateTuning.of(AppSettings(maxConsecutiveHits = maxHits)) })
	private val waiter = FakeWaiter(clock)
	private val events = mutableListOf<JobResponse>()

	private fun runner(handler: JobHandler) =
		JobRunner(persister, listOf(handler), gate, settings, { events += it }, clock, waiter, Random(42))

	private fun queue(
		type: JobType = JobType.SYNC_FEED,
		pace: Pace = Pace.NORMAL,
		status: JobStatus = JobStatus.QUEUED,
		createdAt: Instant = start,
	): Long = requireNotNull(
		jobs.save(
			Job(
				id = null, type = type, status = status, pace = pace, params = "{}", cursor = null, total = 3,
				done = 0, failed = 0, message = null, createdAt = createdAt, startedAt = null, finishedAt = null,
				updatedAt = createdAt,
			),
		).id,
	)

	private fun load(id: Long): Job = jobs.findById(id).get()

	/** Three items; cursor = index of the next item; the last step finishes and counts its item. */
	private fun threeSteps(ctx: JobContext): StepOutcome {
		val i = ctx.cursor?.toInt() ?: 0
		return if (i == 2) StepOutcome.Finished(doneDelta = 1) else StepOutcome.Progress(cursor = "${i + 1}", doneDelta = 1)
	}

	private fun hitRisk() {
		gate.execute<Unit> { throw RiskControlException(-412) }
	}

	private fun paceWaits(range: IntRange) = waiter.waits.filter { it.seconds in range.first..range.last }

	@BeforeEach
	fun clean() {
		jobs.deleteAll()
	}

	@Test
	fun runsQueuedJobToDone() {
		val handler = FakeHandler { threeSteps(it) }
		val runner = runner(handler)
		val id = queue()

		assertTrue(runner.runOnce())

		val job = load(id)
		assertEquals(JobStatus.DONE, job.status)
		assertEquals(3, job.done)
		assertEquals(0, job.failed)
		assertEquals("2", job.cursor)
		assertNotNull(job.startedAt)
		assertNotNull(job.finishedAt)
		assertEquals(listOf(null, "1", "2"), handler.cursors)
		assertEquals(2, waiter.waits.size)
		assertTrue(waiter.waits.all { it.seconds in 3..8 }, "waits ${waiter.waits}")
		assertEquals(
			listOf(JobStatus.RUNNING, JobStatus.RUNNING, JobStatus.RUNNING, JobStatus.DONE),
			events.map { it.status },
		)
		assertEquals(3, events.last().done)
		assertFalse(runner.runOnce())
	}

	@Test
	fun nightPaceWaitsInNightRange() {
		val runner = runner(FakeHandler { threeSteps(it) })
		queue(pace = Pace.NIGHT)

		runner.runOnce()

		assertEquals(2, waiter.waits.size)
		assertTrue(waiter.waits.all { it.seconds in 30..90 }, "waits ${waiter.waits}")
	}

	@Test
	fun riskHitMovesToCooldownThenResumesSameStep() {
		var hit = false
		val retriedAt = mutableListOf<Instant>()
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") {
				if (!hit) {
					hit = true
					hitRisk()
				}
				retriedAt += clock.instant()
			}
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()
		val duringCooldown = mutableListOf<Job>()
		waiter.onAwait = { if (duringCooldown.isEmpty() && gate.status().mode == GateMode.COOLDOWN) duringCooldown += load(id) }

		runner.runOnce()

		val cooling = duringCooldown.single()
		assertEquals(JobStatus.COOLDOWN, cooling.status)
		assertEquals("1", cooling.cursor)
		assertEquals(1, cooling.done)
		val cooldownEvent = events.single { it.status == JobStatus.COOLDOWN }
		val until = assertNotNull(cooldownEvent.cooldownUntil)
		assertTrue(retriedAt.single() >= until, "retried at ${retriedAt.single()} before cooldown end $until")
		assertTrue(waiter.waits.all { it <= Duration.ofSeconds(8) }, "cooldown polls at most 5 s")

		val job = load(id)
		assertEquals(JobStatus.DONE, job.status)
		assertEquals(3, job.done)
		assertEquals(listOf(null, "1", "1", "2"), handler.cursors)
		assertNull(events.last().cooldownUntil)
	}

	@Test
	fun gateStoppedMovesToStoppedRisk() {
		maxHits = 1
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") hitRisk()
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()

		assertTrue(runner.runOnce())

		val job = load(id)
		assertEquals(GateMode.STOPPED, gate.status().mode)
		assertEquals(JobStatus.STOPPED_RISK, job.status)
		assertEquals("1", job.cursor)
		assertEquals(1, job.done)
		assertNull(job.finishedAt)
		assertEquals(listOf(null, "1"), handler.cursors)
		assertEquals(JobStatus.STOPPED_RISK, events.last().status)
		assertFalse(runner.runOnce())
	}

	@Test
	fun riskOnEveryStepNeverEndsDone() {
		val handler = FakeHandler { hitRisk(); threeSteps(it) }
		val runner = runner(handler)
		val id = queue()

		assertTrue(runner.runOnce())

		assertEquals(JobStatus.STOPPED_RISK, load(id).status)
		assertTrue(events.none { it.status == JobStatus.DONE }, "events ${events.map { it.status }}")
		assertEquals(0, load(id).done)
	}

	@Test
	fun resumeAfterStoppedRequeues() {
		maxHits = 1
		var hitting = true
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1" && hitting) hitRisk()
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()
		runner.runOnce()
		assertEquals(JobStatus.STOPPED_RISK, load(id).status)

		val refused = assertFailsWith<BadRequestException> { runner.resume(id) }
		assertEquals("请先在风控提示中点「恢复」，再继续任务", refused.message)
		assertEquals(JobStatus.STOPPED_RISK, load(id).status)

		gate.resumeManually()
		hitting = false
		assertEquals(JobStatus.QUEUED, runner.resume(id).status)
		assertEquals(JobStatus.QUEUED, events.last().status)
		assertTrue(runner.runOnce())

		val job = load(id)
		assertEquals(JobStatus.DONE, job.status)
		assertEquals(3, job.done)
		assertEquals(listOf(null, "1", "1", "2"), handler.cursors)
	}

	@Test
	fun pauseTakesEffectAfterCurrentStep() {
		var id = 0L
		lateinit var runner: JobRunner
		var pausing = true
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1" && pausing) {
				assertEquals(JobStatus.RUNNING, runner.pause(id).status)
				pausing = false
			}
			threeSteps(ctx)
		}
		runner = runner(handler)
		id = queue()

		runner.runOnce()

		val paused = load(id)
		assertEquals(JobStatus.PAUSED, paused.status)
		assertEquals("2", paused.cursor)
		assertEquals(2, paused.done)
		assertEquals(listOf(null, "1"), handler.cursors)
		assertEquals(JobStatus.PAUSED, events.last().status)
		assertFalse(runner.runOnce())

		assertEquals(JobStatus.QUEUED, runner.resume(id).status)
		runner.runOnce()
		assertEquals(JobStatus.DONE, load(id).status)
		assertEquals(3, load(id).done)
		assertEquals(listOf(null, "1", "2"), handler.cursors)
	}

	@Test
	fun pauseDuringCooldownInterruptsTheWait() {
		var id = 0L
		lateinit var runner: JobRunner
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") hitRisk()
			threeSteps(ctx)
		}
		runner = runner(handler)
		id = queue()
		waiter.onAwait = { if (gate.status().mode == GateMode.COOLDOWN) runner.pause(id) }

		runner.runOnce()

		assertEquals(1, waiter.wakes, "pausing the current job wakes the runner")

		assertEquals(JobStatus.PAUSED, load(id).status)
		assertEquals("1", load(id).cursor)
		assertEquals(listOf(null, "1"), handler.cursors)
		// One pace wait before step 2, then the first cooldown poll, during which the pause arrives.
		assertEquals(2, waiter.waits.size)
	}

	@Test
	fun cancelQueuedImmediately() {
		val handler = FakeHandler { threeSteps(it) }
		val runner = runner(handler)
		val id = queue()

		val cancelled = runner.cancel(id)

		assertEquals(JobStatus.CANCELLED, cancelled.status)
		assertNotNull(load(id).finishedAt)
		assertEquals(JobStatus.CANCELLED, events.last().status)
		assertFalse(runner.runOnce())
		assertTrue(handler.cursors.isEmpty())
		assertEquals("任务已结束", assertFailsWith<BadRequestException> { runner.cancel(id) }.message)
	}

	@Test
	fun cancelRunningTakesEffectAfterCurrentStep() {
		var id = 0L
		lateinit var runner: JobRunner
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") runner.cancel(id)
			threeSteps(ctx)
		}
		runner = runner(handler)
		id = queue()

		runner.runOnce()

		val job = load(id)
		assertEquals(JobStatus.CANCELLED, job.status)
		assertEquals(2, job.done)
		assertNotNull(job.finishedAt)
		assertEquals(listOf(null, "1"), handler.cursors)
	}

	@Test
	fun notLoggedInFails() {
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") throw NotLoggedInException()
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()

		runner.runOnce()

		val job = load(id)
		assertEquals(JobStatus.FAILED, job.status)
		assertEquals("登录已失效，请重新登录", job.message)
		assertEquals(1, job.done)
		assertNotNull(job.finishedAt)
		assertEquals(listOf(null, "1"), handler.cursors)
		assertEquals(JobStatus.FAILED, events.last().status)
	}

	@Test
	fun unexpectedExceptionFailsWithoutLeakingDetails() {
		val handler = FakeHandler { throw IllegalStateException("db password=hunter2 at /Users/someone/data") }
		val runner = runner(handler)
		val id = queue()

		runner.runOnce()

		val job = load(id)
		assertEquals(JobStatus.FAILED, job.status)
		assertEquals("任务执行时发生内部错误", job.message)
		assertEquals("任务执行时发生内部错误", events.last().message)
	}

	@Test
	fun transportFailureIsRetriedAfterPaceWait() {
		var failures = 0
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1" && failures < 2) {
				failures++
				throw BilibiliApiException(-1, "连接 B 站失败或超时，请稍后再试")
			}
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()

		runner.runOnce()

		val job = load(id)
		assertEquals(JobStatus.DONE, job.status)
		assertEquals(3, job.done)
		assertEquals(0, job.failed)
		assertEquals(listOf(null, "1", "1", "1", "2"), handler.cursors)
		assertEquals(4, paceWaits(3..8).size)
		assertEquals(4, waiter.waits.size)
	}

	@Test
	fun transportFailingThreeTimesInARowFails() {
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") throw BilibiliApiException(-1, "连接 B 站失败或超时，请稍后再试")
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()

		runner.runOnce()

		val job = load(id)
		assertEquals(JobStatus.FAILED, job.status)
		assertEquals("网络请求多次失败", job.message)
		assertEquals(listOf(null, "1", "1", "1"), handler.cursors)
		assertEquals(3, paceWaits(3..8).size)
	}

	@Test
	fun uncaughtBilibiliErrorFailsWithItsMessage() {
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") throw BilibiliApiException(22115, "关注失败，已达上限")
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()

		runner.runOnce()

		val job = load(id)
		assertEquals(JobStatus.FAILED, job.status)
		assertEquals(1, job.failed)
		assertEquals("关注失败，已达上限", job.message)
		assertEquals(listOf(null, "1"), handler.cursors)
	}

	@Test
	fun riskControlTheGateMissedStillCoolsDownBeforeTheRetry() {
		var thrown = false
		val retriedAt = mutableListOf<Instant>()
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") {
				if (!thrown) {
					thrown = true
					// As from an exempt call: the gate never saw it and stays OPEN.
					throw RiskControlException(-352)
				}
				retriedAt += clock.instant()
			}
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()

		runner.runOnce()

		assertEquals(JobStatus.DONE, load(id).status)
		assertEquals(1, gate.status().consecutiveHits)
		val cooldownEvent = events.single { it.status == JobStatus.COOLDOWN }
		val until = assertNotNull(cooldownEvent.cooldownUntil)
		assertTrue(retriedAt.single() >= until, "retried at ${retriedAt.single()} before cooldown end $until")
		assertEquals(listOf(null, "1", "1", "2"), handler.cursors)
	}

	@Test
	fun stepThrowingAnErrorFailsTheJobAndTheRunnerCarriesOn() {
		var firstId = 0L
		val handler = FakeHandler { ctx -> if (ctx.jobId == firstId) TODO("not written yet") else threeSteps(ctx) }
		val runner = runner(handler)
		firstId = queue(createdAt = start)
		val secondId = queue(createdAt = start.plusSeconds(1))

		assertTrue(runner.runOnce())

		assertEquals(JobStatus.FAILED, load(firstId).status)
		assertEquals("任务执行时发生内部错误", load(firstId).message)
		assertNotNull(load(firstId).finishedAt)

		assertTrue(runner.runOnce())
		assertEquals(JobStatus.DONE, load(secondId).status)
	}

	@Test
	fun failedOutcomeEndsTheJobFailedWithItsMessage() {
		val handler = FakeHandler { ctx ->
			if (ctx.cursor == "1") StepOutcome.Failed("连续 5 人失败，已停止：请求错误", failedDelta = 1) else threeSteps(ctx)
		}
		val runner = runner(handler)
		val id = queue()

		runner.runOnce()

		val job = load(id)
		assertEquals(JobStatus.FAILED, job.status)
		assertEquals("连续 5 人失败，已停止：请求错误", job.message)
		assertEquals(1, job.done)
		assertEquals(1, job.failed)
		assertNotNull(job.finishedAt)
		assertEquals(JobStatus.FAILED, events.last().status)
	}

	@Test
	fun nextJobWaitsAPaceAfterThePreviousJobsLastStep() {
		val stepAt = mutableListOf<Instant>()
		val handler = FakeHandler { ctx ->
			stepAt += clock.instant()
			threeSteps(ctx)
		}
		val runner = runner(handler)
		queue(createdAt = start)
		queue(createdAt = start.plusSeconds(1))

		runner.runOnce()
		val firstJobEnd = stepAt.last()
		runner.runOnce()

		val gap = Duration.between(firstJobEnd, stepAt[3])
		assertTrue(gap >= Duration.ofSeconds(3), "second job started $gap after the first job's last step")
		assertEquals(5, paceWaits(3..8).size)
	}

	@Test
	fun nextJobWaitsOnlyTheRestOfThePace() {
		val handler = FakeHandler { threeSteps(it) }
		val runner = runner(handler)
		queue(createdAt = start)
		runner.runOnce()
		waiter.waits.clear()

		clock.now = clock.now.plusSeconds(2)
		queue(createdAt = start.plusSeconds(1))
		runner.runOnce()
		val firstWait = waiter.waits.first()
		assertTrue(firstWait.seconds in 1..6, "first wait $firstWait should be the pace less the 2 s already passed")

		waiter.waits.clear()
		clock.now = clock.now.plusSeconds(60)
		queue(createdAt = start.plusSeconds(2))
		runner.runOnce()
		assertEquals(2, waiter.waits.size, "a pace has long passed: no wait before the first step")
	}

	@Test
	fun jobWithoutHandlerFails() {
		val runner = runner(FakeHandler { threeSteps(it) })
		val id = queue(type = JobType.UNFOLLOW)

		runner.runOnce()

		assertEquals(JobStatus.FAILED, load(id).status)
		assertEquals("暂不支持该任务类型", load(id).message)
	}

	@Test
	fun cooldownJobLeftFromLastRunWaitsAPaceBeforeItsFirstStep() {
		val handler = FakeHandler { threeSteps(it) }
		val runner = runner(handler)
		val id = queue(status = JobStatus.COOLDOWN)

		runner.runOnce()

		assertEquals(JobStatus.DONE, load(id).status)
		assertEquals(3, waiter.waits.size)
	}

	@Test
	fun onlyOneActiveJob() {
		val second = mutableListOf<JobStatus>()
		var secondId = 0L
		val handler = FakeHandler { ctx ->
			if (ctx.jobId != secondId) second += load(secondId).status
			threeSteps(ctx)
		}
		val runner = runner(handler)
		val firstId = queue(createdAt = start)
		secondId = queue(createdAt = start.plusSeconds(1))

		runner.runOnce()

		assertEquals(JobStatus.DONE, load(firstId).status)
		assertEquals(JobStatus.QUEUED, load(secondId).status)
		assertEquals(listOf(JobStatus.QUEUED, JobStatus.QUEUED, JobStatus.QUEUED), second)

		runner.runOnce()

		assertEquals(JobStatus.DONE, load(secondId).status)
		assertTrue(requireNotNull(load(secondId).startedAt) >= requireNotNull(load(firstId).finishedAt))
	}

	/** Starts a real runner with a 60 s pace, waits until its job finished one step and is in the pace wait. */
	private fun withRunnerInLongPaceWait(block: (JobRunner, Long) -> Unit) {
		settings.update(AppSettings(normalPaceMinSeconds = 60, normalPaceMaxSeconds = 60))
		val realClock = Clock.systemUTC()
		val handler = FakeHandler { StepOutcome.Progress(cursor = "x", doneDelta = 1) }
		val runner = JobRunner(
			persister, listOf(handler), TestGates.gate(realClock), settings, {}, realClock, ConditionWaiter(), Random(1),
		)
		try {
			val id = queue(createdAt = realClock.instant())
			runner.start()
			awaitUntil(Duration.ofSeconds(5)) { load(id).done >= 1 }
			block(runner, id)
			assertEquals(1, handler.cursors.size)
		} finally {
			runner.stop()
			settings.update(AppSettings())
		}
	}

	private fun awaitUntil(limit: Duration, condition: () -> Boolean) {
		val deadline = System.nanoTime() + limit.toNanos()
		while (!condition() && System.nanoTime() < deadline) Thread.sleep(20)
		assertTrue(condition(), "condition not met within $limit")
	}

	@Test
	fun pauseEndsALongPaceWaitAtOnce() = withRunnerInLongPaceWait { runner, id ->
		assertEquals(JobStatus.RUNNING, runner.pause(id).status)

		awaitUntil(Duration.ofSeconds(2)) { load(id).status == JobStatus.PAUSED }
	}

	@Test
	fun cancelEndsALongPaceWaitAtOnce() = withRunnerInLongPaceWait { runner, id ->
		runner.cancel(id)

		awaitUntil(Duration.ofSeconds(2)) { load(id).status == JobStatus.CANCELLED }
		assertNotNull(load(id).finishedAt)
	}

	@Test
	fun backgroundThreadPicksUpWokenJobAndStopsDuringPaceWait() {
		settings.update(AppSettings(normalPaceMinSeconds = 60, normalPaceMaxSeconds = 60))
		try {
			val realClock = Clock.systemUTC()
			val handler = FakeHandler { StepOutcome.Progress(cursor = "x", doneDelta = 1) }
			val runner = JobRunner(
				persister, listOf(handler), TestGates.gate(realClock), settings, {}, realClock, ConditionWaiter(), Random(1),
			)
			runner.start()
			val id = queue(createdAt = realClock.instant())
			runner.wake()

			val deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos()
			while (load(id).done < 1 && System.nanoTime() < deadline) Thread.sleep(20)
			assertEquals(1, load(id).done)

			val stopStarted = System.nanoTime()
			runner.stop()
			val stopTook = Duration.ofNanos(System.nanoTime() - stopStarted)

			assertTrue(stopTook < Duration.ofSeconds(2), "stop took $stopTook")
			assertEquals(1, handler.cursors.size)
			// Left RUNNING on shutdown; JobRecovery requeues it on the next start.
			assertEquals(JobStatus.RUNNING, load(id).status)
		} finally {
			settings.update(AppSettings())
		}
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
