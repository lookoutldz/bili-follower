package io.github.lookoutldz.bilifollower.component.events

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import io.github.lookoutldz.bilifollower.dto.GateStatusResponse
import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.repository.JobRepository
import io.github.lookoutldz.bilifollower.service.job.JobEventSink
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.context.SmartLifecycle
import org.springframework.stereotype.Component
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Pushes job and gate changes to SSE clients (`gate` and `job` events) and keeps connections alive with a comment
 * heartbeat. Never throws out of [jobChanged] or the gate listener: a failing emitter is dropped.
 *
 * An expired cooldown is not a gate state change, so a one-shot timer emits a fresh gate event just after
 * `cooldownUntil`. Gate payloads are always built from a fresh status at send time.
 */
@Component
class EventHub(
	private val gate: BilibiliGate,
	private val jobs: JobRepository,
	private val mapper: ObjectMapper,
	private val clock: Clock,
	private val scheduler: ScheduledExecutorService,
) : JobEventSink, SmartLifecycle {
	private val log = LoggerFactory.getLogger(javaClass)
	private val emitters = CopyOnWriteArrayList<SseEmitter>()
	private val jobListeners = CopyOnWriteArrayList<(JobResponse) -> Unit>()
	private val timerLock = ReentrantLock()
	private var cooldownTimer: ScheduledFuture<*>? = null // guarded by [timerLock]
	private var timerFor: Instant? = null // guarded by [timerLock]

	@Volatile
	private var running = false

	@PostConstruct
	fun init() {
		gate.onChange { broadcastGate() }
		scheduler.scheduleAtFixedRate(::heartbeat, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS)
	}

	override fun start() {
		running = true
	}

	/**
	 * Ends every stream. Runs before the web server's graceful shutdown (higher phase stops first), which would
	 * otherwise wait for these never-ending async requests until its timeout.
	 */
	override fun stop() {
		running = false
		val open = emitters.toList()
		emitters.clear()
		open.forEach {
			try {
				it.complete()
			} catch (e: Exception) {
				log.debug("Could not complete emitter", e)
			}
		}
	}

	override fun isRunning(): Boolean = running

	override fun getPhase(): Int = Int.MAX_VALUE

	/** Creates and registers an emitter that has no timeout; it first receives the current state. */
	fun subscribe(): SseEmitter = SseEmitter(0L).also { register(it) }

	fun register(emitter: SseEmitter) {
		emitters += emitter
		val remove = Runnable { emitters.remove(emitter) }
		emitter.onCompletion(remove)
		emitter.onTimeout(remove)
		emitter.onError { remove.run() }
		sendTo(emitter, gateEvent())
		try {
			jobs.findByStatusIn(JobStatus.entries.filterNot { it.isTerminal }).forEach { job ->
				sendTo(emitter, jobEvent(JobResponse.of(job, gate.status())))
			}
		} catch (e: Exception) {
			log.warn("Could not send initial jobs to a client", e)
		}
	}

	/** Lets internal consumers (e.g. keep-awake) observe job changes without being another [JobEventSink]. */
	fun addJobListener(listener: (JobResponse) -> Unit) {
		jobListeners += listener
	}

	override fun jobChanged(job: JobResponse) {
		try {
			val event = jobEvent(job)
			emitters.forEach { sendTo(it, event) }
		} catch (e: Exception) {
			log.warn("Could not push job {}", job.id, e)
		}
		jobListeners.forEach {
			try {
				it(job)
			} catch (e: Exception) {
				log.warn("Job listener failed for job {}", job.id, e)
			}
		}
	}

	/** Sends an SSE comment to every client; those that fail are dropped. */
	fun heartbeat() {
		emitters.forEach { sendTo(it, SseEmitter.event().comment("ping")) }
	}

	fun broadcastGate() {
		try {
			val event = gateEvent()
			emitters.forEach { sendTo(it, event) }
		} catch (e: Exception) {
			log.warn("Could not push gate status", e)
		}
	}

	private fun gateEvent(): SseEmitter.SseEventBuilder {
		val response = GateStatusResponse.of(gate)
		if (response.mode == GateMode.COOLDOWN) response.cooldownUntil?.let(::scheduleCooldownEnd)
		return SseEmitter.event().name("gate").data(mapper.writeValueAsString(response))
	}

	private fun jobEvent(job: JobResponse): SseEmitter.SseEventBuilder =
		SseEmitter.event().name("job").id(job.id.toString()).data(mapper.writeValueAsString(job))

	private fun scheduleCooldownEnd(until: Instant) {
		timerLock.withLock {
			if (timerFor == until && cooldownTimer?.isDone == false) return
			cooldownTimer?.cancel(false)
			timerFor = until
			val delay = Duration.between(clock.instant(), until).plusSeconds(1).toMillis().coerceAtLeast(0)
			cooldownTimer = try {
				scheduler.schedule(::broadcastGate, delay, TimeUnit.MILLISECONDS)
			} catch (e: Exception) {
				log.warn("Could not schedule the cooldown-end event", e)
				null
			}
		}
	}

	private fun sendTo(emitter: SseEmitter, event: SseEmitter.SseEventBuilder) {
		try {
			emitter.send(event)
		} catch (e: Exception) {
			emitters.remove(emitter)
		}
	}

	private companion object {
		const val HEARTBEAT_SECONDS = 25L
	}
}
