package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.exception.RiskCooldownException
import io.github.lookoutldz.bilifollower.service.SettingsService
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.locks.ReentrantLock
import java.util.random.RandomGenerator
import kotlin.concurrent.withLock

/**
 * Runs jobs one at a time, step by step, on a single background virtual thread ([start]/[stop]).
 *
 * - Picks a job left RUNNING/COOLDOWN, else the oldest QUEUED one. Only this runner moves jobs into RUNNING or
 *   COOLDOWN, so at most one job is active.
 * - Between steps it waits a random whole number of seconds in the job's pace range. Pause, cancel and shutdown end
 *   the wait at once; other wakes do not shorten it.
 * - The first step of a newly claimed job waits out the rest of a pace interval since the runner's previous step, so
 *   back-to-back jobs keep the pace too.
 * - Risk control → COOLDOWN with the cursor unchanged, polling the gate at most every [COOLDOWN_POLL] until it is
 *   OPEN (then one pace wait and the same step again) or STOPPED (→ STOPPED_RISK). A risk-control error the gate did
 *   not record (it is still OPEN) is recorded here, so a cooldown always applies before the retry.
 * - A step that returns [StepOutcome.Failed] or throws anything unexpected (Errors included) fails the job; the
 *   runner carries on with the next one. A [VirtualMachineError] is logged and rethrown.
 * - Transport failures (code -1) are retried after a pace wait; [MAX_TRANSPORT_FAILURES] in a row fail the job.
 *
 * Steps and gate calls never run inside a transaction or under [controlLock]; the runner's own writes are short
 * [JobPersister] transactions. [controlLock] makes claiming a job and leaving it atomic with respect to
 * [pause]/[resume]/[cancel], which must not be called from inside a transaction.
 */
class JobRunner(
	private val persister: JobPersister,
	handlers: List<JobHandler>,
	private val gate: BilibiliGate,
	private val settings: SettingsService,
	private val events: JobEventSink,
	private val clock: Clock,
	private val waiter: Waiter,
	private val random: RandomGenerator,
) {
	private val log = LoggerFactory.getLogger(javaClass)

	private val handlers: Map<JobType, JobHandler> = handlers.associateBy { it.type }.also {
		require(it.size == handlers.size) { "More than one JobHandler for a job type: ${handlers.map { h -> h.type }}" }
	}

	private val controlLock = ReentrantLock()
	private var currentId: Long? = null // guarded by controlLock

	/** PAUSED or CANCELLED, requested for the current job; written under [controlLock]. */
	@Volatile
	private var requested: JobStatus? = null

	/** Set by [stop]; ends waits and makes the runner let go of its job. */
	@Volatile
	private var stopping = false

	/** When the runner's last step ended; only touched by the runner thread. */
	private var lastStepEnd: Instant? = null

	private val lifecycleLock = ReentrantLock()
	private var thread: Thread? = null // guarded by lifecycleLock

	fun start() {
		lifecycleLock.withLock {
			if (thread != null) return
			stopping = false
			thread = Thread.ofVirtual().name("job-runner").start(::loop)
		}
		log.info("Job runner started")
	}

	/** Stops the thread, ending any wait at once. A step in flight finishes first; its job stays RUNNING for recovery. */
	fun stop() {
		val t = lifecycleLock.withLock {
			stopping = true
			thread.also { thread = null }
		} ?: return
		waiter.wake()
		if (!t.join(STOP_GRACE)) {
			log.warn("Job runner did not stop within {}, interrupting", STOP_GRACE)
			t.interrupt()
			t.join(STOP_GRACE)
		}
	}

	/** Tells an idle runner to look for work. */
	fun wake() = waiter.wake()

	/** QUEUED → PAUSED now; the current job pauses after its step. */
	fun pause(id: Long): Job = control {
		val job = load(id)
		when {
			id == currentId -> {
				if (requested == null) requested = JobStatus.PAUSED
				job
			}
			job.status == JobStatus.QUEUED || job.status.isActive -> transition(id) { it.status = JobStatus.PAUSED }
			else -> throw BadRequestException("当前状态不能暂停")
		}
	}

	/** PAUSED or STOPPED_RISK (gate no longer stopped) → QUEUED; withdraws a pause not yet applied to the current job. */
	fun resume(id: Long): Job = control {
		val job = load(id)
		when {
			id == currentId && requested == JobStatus.PAUSED -> {
				requested = null
				job
			}
			job.status == JobStatus.PAUSED -> transition(id) { it.status = JobStatus.QUEUED }
			job.status == JobStatus.STOPPED_RISK -> {
				if (gate.status().mode == GateMode.STOPPED) throw BadRequestException("请先在风控提示中点「恢复」，再继续任务")
				transition(id) { it.status = JobStatus.QUEUED }
			}
			else -> throw BadRequestException("当前状态不能继续")
		}
	}

	/** Unfinished jobs → CANCELLED now; the current job is cancelled after its step. */
	fun cancel(id: Long): Job = control {
		val job = load(id)
		when {
			id == currentId -> {
				requested = JobStatus.CANCELLED
				job
			}
			job.status.isTerminal -> throw BadRequestException("任务已结束")
			else -> transition(id) {
				it.status = JobStatus.CANCELLED
				it.finishedAt = clock.instant()
			}
		}
	}

	fun response(job: Job): JobResponse = JobResponse.of(job, gate.status())

	/** Claims the next job and works on it until it leaves RUNNING/COOLDOWN or the runner stops. False if there was none. */
	internal fun runOnce(): Boolean {
		val job = controlLock.withLock {
			persister.claimNext()?.also {
				currentId = it.id
				requested = null
			}
		} ?: return false
		log.info(
			"Job {} ({}) claimed: status={}, done={}, failed={}, message={}",
			job.id, job.type, job.status, job.done, job.failed, job.message,
		)
		try {
			emit(job)
			work(job)
		} finally {
			controlLock.withLock {
				currentId = null
				requested = null
			}
		}
		return true
	}

	private fun loop() {
		while (!stopping) {
			val worked = try {
				runOnce()
			} catch (e: Throwable) {
				log.error("Job runner error", e)
				if (e is VirtualMachineError) throw e
				waiter.await(ERROR_BACKOFF)
				continue
			}
			if (!worked && !stopping) waiter.await(IDLE_POLL)
		}
		log.info("Job runner stopped")
	}

	private fun work(claimed: Job) {
		val id = requireNotNull(claimed.id) { "Claimed jobs are persisted" }
		val handler = handlers[claimed.type] ?: return fail(id, "暂不支持该任务类型")
		var job = claimed
		// A job resumed from COOLDOWN (e.g. after a restart) waits a pace before its retry, like every later step.
		var paceFirst = claimed.status == JobStatus.COOLDOWN
		var transportFailures = 0
		while (true) {
			if (applyRequested(id) || stopping) return
			if (job.status == JobStatus.COOLDOWN) {
				when (awaitGateOpen()) {
					null -> continue
					GateMode.STOPPED -> return leave(id) { it.status = JobStatus.STOPPED_RISK }
					else -> {
						job = save(id) { it.status = JobStatus.RUNNING }
						paceFirst = true
					}
				}
			}
			// The first step of a claim only waits out what is left of a pace since the previous job's last step.
			val paced = if (paceFirst) paceWait(job.pace) else lastStepEnd?.let { paceWait(job.pace, since = it) } ?: true
			if (!paced) continue
			paceFirst = true
			val outcome = try {
				handler.step(JobContext(id, job.params, job.cursor))
			} catch (e: Throwable) {
				if (stopping && e !is VirtualMachineError) {
					log.info("Step of job {} ended by shutdown: {}", id, e.toString())
					return
				}
				when {
					e is RiskControlException -> {
						// Normally recorded by the gate; one it missed must still start a cooldown, or the retry follows at once.
						if (gate.status().mode == GateMode.OPEN) gate.recordRiskHit()
						val gateNow = gate.status()
						log.warn(
							"Job {} hit risk control: code={}, gate={}, cooldownUntil={}",
							id, e.code, gateNow.mode, gateNow.cooldownUntil,
						)
						job = save(id) { it.status = JobStatus.COOLDOWN }
						continue
					}
					e is RiskCooldownException && e.remaining != null -> {
						log.info("Job {} refused by the gate (cooling down): remaining={}, cooldownUntil={}", id, e.remaining, gate.status().cooldownUntil)
						job = save(id) { it.status = JobStatus.COOLDOWN }
						continue
					}
					e is RiskCooldownException -> {
						log.warn("Job {} refused by the gate: Bilibili requests are stopped", id)
						return leave(id) { it.status = JobStatus.STOPPED_RISK }
					}
					e is NotLoggedInException -> return fail(id, "登录已失效，请重新登录", cause = e)
					e is BilibiliApiException && e.code == TRANSPORT_ERROR -> {
						transportFailures++
						log.warn(
							"Job {} step failed to reach Bilibili ({}/{}), will retry: {}",
							id, transportFailures, MAX_TRANSPORT_FAILURES, e.message,
						)
						if (transportFailures >= MAX_TRANSPORT_FAILURES) return fail(id, "网络请求多次失败", cause = e)
						continue
					}
					e is BilibiliApiException -> return fail(id, e.message ?: "B 站返回错误", failedDelta = 1, cause = e)
					e is BadRequestException -> return fail(id, e.message ?: INTERNAL_ERROR, cause = e)
					else -> {
						log.error("Job {} step failed", id, e)
						if (e is VirtualMachineError) throw e
						return fail(id, INTERNAL_ERROR)
					}
				}
			} finally {
				lastStepEnd = clock.instant()
			}
			transportFailures = 0
			when (outcome) {
				is StepOutcome.Progress -> job = save(id) {
					it.cursor = outcome.cursor
					it.done += outcome.doneDelta
					it.failed += outcome.failedDelta
					outcome.message?.let { m -> it.message = m }
				}
				is StepOutcome.Failed -> return leave(id) {
					it.status = JobStatus.FAILED
					it.done += outcome.doneDelta
					it.failed += outcome.failedDelta
					it.message = outcome.message
					it.finishedAt = clock.instant()
				}
				is StepOutcome.Finished -> return leave(id) {
					it.status = JobStatus.DONE
					it.done += outcome.doneDelta
					it.failed += outcome.failedDelta
					outcome.message?.let { m -> it.message = m }
					it.finishedAt = clock.instant()
				}
			}
		}
	}

	/** Applies a pending pause/cancel to the current job; true if the runner should let go of it. */
	private fun applyRequested(id: Long): Boolean {
		val target = requested ?: return false
		leave(id) {
			it.status = target
			if (target == JobStatus.CANCELLED) it.finishedAt = clock.instant()
		}
		return true
	}

	private fun fail(id: Long, message: String, failedDelta: Int = 0, cause: Throwable? = null) {
		if (cause != null) log.warn("Job {} failed by {}: {}", id, cause.javaClass.name, cause.message)
		leave(id) { failJob(it, message, failedDelta) }
	}

	private fun failJob(it: Job, message: String, failedDelta: Int) {
		it.status = JobStatus.FAILED
		it.message = message
		it.failed += failedDelta
		it.finishedAt = clock.instant()
	}

	/** Moves the current job out of RUNNING/COOLDOWN and releases it atomically; a pending cancel still wins. */
	private fun leave(id: Long, change: (Job) -> Unit) {
		val job = controlLock.withLock {
			val updated = transition(id) {
				change(it)
				if (requested == JobStatus.CANCELLED && !it.status.isTerminal) {
					it.status = JobStatus.CANCELLED
					it.finishedAt = clock.instant()
				}
			}
			currentId = null
			requested = null
			updated
		}
		emit(job)
	}

	private fun save(id: Long, change: (Job) -> Unit): Job = transition(id, change).also(::emit)

	/** Updates the job and logs a status change, if any. */
	private fun transition(id: Long, change: (Job) -> Unit): Job {
		var from: JobStatus? = null
		val job = persister.update(id) {
			from = it.status
			change(it)
		}
		if (from != job.status) {
			log.info(
				"Job {} ({}): {} -> {}, done={}, failed={}, message={}",
				id, job.type, from, job.status, job.done, job.failed, job.message,
			)
		}
		return job
	}

	private fun interrupting() = stopping || requested != null

	/** Polls the gate until it is no longer cooling down; null if interrupted by pause/cancel/shutdown. */
	private fun awaitGateOpen(): GateMode? {
		while (!interrupting()) {
			val status = gate.status()
			if (status.mode != GateMode.COOLDOWN) return status.mode
			val untilEnd = status.cooldownUntil?.let { Duration.between(clock.instant(), it) } ?: COOLDOWN_POLL
			waiter.await(untilEnd.coerceIn(MIN_POLL, COOLDOWN_POLL))
		}
		return null
	}

	/**
	 * Waits the pace's random interval, less the time passed [since] (if given; nothing passed when null); true at
	 * once if none is left. False if interrupted by pause/cancel/shutdown.
	 */
	private fun paceWait(pace: Pace, since: Instant? = null): Boolean {
		val s = settings.get()
		val (min, max) = when (pace) {
			Pace.NORMAL -> s.normalPaceMinSeconds to s.normalPaceMaxSeconds
			Pace.NIGHT -> s.nightPaceMinSeconds to s.nightPaceMaxSeconds
		}
		val interval = Duration.ofSeconds(random.nextLong(min.toLong(), max.toLong() + 1))
		// Capped by the interval, so a backwards wall-clock jump cannot lengthen the wait.
		val elapsed = since?.let { Duration.between(it, clock.instant()) }?.coerceAtLeast(Duration.ZERO) ?: Duration.ZERO
		val total = minOf(interval.minus(elapsed), interval)
		if (total.isNegative || total.isZero) return !interrupting()
		val deadline = clock.instant().plus(total)
		var remaining = total
		while (!interrupting()) {
			if (waiter.await(remaining) == WakeReason.ELAPSED) return !interrupting()
			// Woken for another reason (e.g. a new job queued): keep waiting out the rest.
			remaining = minOf(Duration.between(clock.instant(), deadline), total)
			if (remaining.isNegative || remaining.isZero) return !interrupting()
		}
		return false
	}

	/**
	 * Runs a control [action] under [controlLock], then wakes the runner: a pause/cancel of the current job ends its
	 * wait at once, and a resumed job is picked up by an idle runner.
	 */
	private fun control(action: () -> Job): Job {
		val job = controlLock.withLock(action)
		waiter.wake()
		emit(job)
		return job
	}

	private fun load(id: Long): Job = persister.find(id) ?: throw BadRequestException("任务不存在")

	private fun emit(job: Job) {
		try {
			events.jobChanged(response(job))
		} catch (e: Exception) {
			log.warn("Job event sink failed", e)
		}
	}

	private companion object {
		const val TRANSPORT_ERROR = -1
		const val MAX_TRANSPORT_FAILURES = 3
		const val INTERNAL_ERROR = "任务执行时发生内部错误"
		val COOLDOWN_POLL: Duration = Duration.ofSeconds(5)
		val MIN_POLL: Duration = Duration.ofSeconds(1)
		val IDLE_POLL: Duration = Duration.ofMinutes(1)
		val ERROR_BACKOFF: Duration = Duration.ofSeconds(30)
		val STOP_GRACE: Duration = Duration.ofSeconds(10)
	}
}
