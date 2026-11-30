package io.github.lookoutldz.bilifollower.component.events

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.support.TestGates
import io.github.lookoutldz.bilifollower.support.TestJobs
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter
import tools.jackson.databind.json.JsonMapper
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EventHubTest {

	private class FixedClock(private val now: Instant) : Clock() {
		override fun getZone() = ZoneOffset.UTC
		override fun withZone(zone: java.time.ZoneId?): Clock = this
		override fun instant(): Instant = now
	}

	/** Records the delay and command of each one-shot task without running it; periodic tasks are not run either. */
	private class RecordingScheduler : ScheduledThreadPoolExecutor(1) {
		val delaysMillis = CopyOnWriteArrayList<Long>()
		val commands = CopyOnWriteArrayList<Runnable>()
		val futures = CopyOnWriteArrayList<ScheduledFuture<*>>()

		override fun schedule(command: Runnable, delay: Long, unit: TimeUnit): ScheduledFuture<*> {
			delaysMillis += unit.toMillis(delay)
			commands += command
			return super.schedule({}, 1, TimeUnit.HOURS).also { futures += it }
		}
	}

	/** An emitter that records events as `name|data` (or `:comment`) instead of writing to a response. */
	private class FakeEmitter(private val failing: Boolean = false) : SseEmitter(0L) {
		val sent = CopyOnWriteArrayList<String>()
		var completed = false

		override fun complete() {
			completed = true
		}

		override fun send(builder: SseEventBuilder) {
			if (failing) throw IOException("broken pipe")
			sent += builder.build().joinToString("") { (it.data as? String) ?: it.data.toString() }
		}
	}

	private val clock = FixedClock(Instant.parse("2026-01-01T00:00:00Z"))
	private val gate: BilibiliGate = TestGates.gate(clock)
	private var jobs = listOf(TestJobs.job(1, JobStatus.RUNNING), TestJobs.job(2, JobStatus.DONE), TestJobs.job(3, JobStatus.QUEUED))
	private val scheduler = RecordingScheduler()
	private val hub = EventHub(gate, TestJobs.repository { jobs }, JsonMapper.builder().build(), clock, scheduler).also { it.init() }

	@AfterEach
	fun close() {
		scheduler.shutdownNow()
	}

	private fun hit() = assertFailsWith<RiskControlException> { gate.execute { throw RiskControlException(-412) } }

	@Test
	fun connectSendsGateThenNonTerminalJobs() {
		val emitter = FakeEmitter()
		hub.register(emitter)

		assertEquals(3, emitter.sent.size)
		assertTrue("event:gate" in emitter.sent[0] && "\"mode\":\"OPEN\"" in emitter.sent[0], emitter.sent[0])
		assertTrue("event:job" in emitter.sent[1] && "\"id\":1" in emitter.sent[1], emitter.sent[1])
		assertTrue("\"id\":3" in emitter.sent[2], emitter.sent[2])
	}

	@Test
	fun jobChangedIsSentAsJobEvent() {
		val emitter = FakeEmitter().also { hub.register(it) }
		emitter.sent.clear()

		hub.jobChanged(TestJobs.response(7, JobStatus.RUNNING, done = 4))

		assertEquals(1, emitter.sent.size)
		val text = emitter.sent.single()
		assertTrue("event:job" in text, text)
		assertTrue("\"id\":7" in text && "\"status\":\"RUNNING\"" in text && "\"done\":4" in text, text)
	}

	@Test
	fun failingEmitterIsDroppedAndNeverThrows() {
		val bad = FakeEmitter(failing = true)
		val good = FakeEmitter().also { hub.register(it) }
		hub.register(bad)
		good.sent.clear()

		hub.jobChanged(TestJobs.response(1, JobStatus.RUNNING))
		hub.jobChanged(TestJobs.response(1, JobStatus.DONE))

		assertEquals(2, good.sent.size)
		assertTrue(bad.sent.isEmpty())
	}

	@Test
	fun gateChangeIsPushedFromFreshStatus() {
		val emitter = FakeEmitter().also { hub.register(it) }
		emitter.sent.clear()

		hit()

		val text = emitter.sent.last { "event:gate" in it }
		assertTrue("\"mode\":\"COOLDOWN\"" in text, text)
	}

	@Test
	fun cooldownSchedulesOneShotGateEventAfterExpiry() {
		hit()
		val emitter = FakeEmitter()
		hub.register(emitter)
		hub.register(FakeEmitter())

		// Scheduled once for the same cooldownUntil, one second after it.
		assertEquals(listOf(Duration.ofHours(1).plusSeconds(1).toMillis()), scheduler.delaysMillis)
		emitter.sent.clear()
		scheduler.commands.single().run()
		assertEquals(1, emitter.sent.count { "event:gate" in it })
	}

	@Test
	fun heartbeatSendsCommentAndDropsFailures() {
		val good = FakeEmitter().also { hub.register(it) }
		hub.register(FakeEmitter(failing = true))
		good.sent.clear()

		hub.heartbeat()

		assertEquals(listOf(":ping\n\n"), good.sent.toList())
		assertEquals(GateMode.OPEN, gate.status().mode)
	}

	@Test
	fun jobListenersAreNotifiedAndTheirFailuresIgnored() {
		val seen = mutableListOf<Long>()
		hub.addJobListener { error("boom") }
		hub.addJobListener { seen += it.id }

		hub.jobChanged(TestJobs.response(9, JobStatus.RUNNING))

		assertEquals(listOf(9L), seen)
	}

	@Test
	fun stopCompletesAndForgetsAllEmitters() {
		val a = FakeEmitter().also { hub.register(it) }
		val b = FakeEmitter().also { hub.register(it) }
		hub.start()

		hub.stop()

		assertTrue(a.completed && b.completed)
		assertFalse(hub.isRunning)
		a.sent.clear()
		hub.jobChanged(TestJobs.response(1, JobStatus.RUNNING))
		assertTrue(a.sent.isEmpty())
		assertEquals(Int.MAX_VALUE, hub.phase)
	}
}
