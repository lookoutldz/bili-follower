package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.exception.RiskCooldownException
import io.github.lookoutldz.bilifollower.support.InMemoryGateStateStore
import io.github.lookoutldz.bilifollower.support.TestGates
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BilibiliGatePersistenceTest {

	private class MutableClock(var now: Instant) : Clock() {
		override fun getZone() = ZoneOffset.UTC
		override fun withZone(zone: java.time.ZoneId?): Clock = this
		override fun instant(): Instant = now
	}

	private val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
	private val store = InMemoryGateStateStore()

	private fun newGate(tuning: () -> GateTuning = { TestGates.DEFAULT_TUNING }) =
		TestGates.gate(clock, store = store, tuning = tuning)

	private fun hit(gate: BilibiliGate) =
		assertFailsWith<RiskControlException> { gate.execute { throw RiskControlException(-412) } }

	@Test
	fun cooldownSurvivesNewInstance() {
		val first = newGate()
		hit(first)
		val before = first.status()

		val second = newGate()

		assertEquals(GateMode.COOLDOWN, second.status().mode)
		assertEquals(before.cooldownUntil, second.status().cooldownUntil)
		assertEquals(1, second.status().consecutiveHits)
		assertFailsWith<RiskCooldownException> { second.execute { 1 } }
	}

	@Test
	fun expiredCooldownStartsOpenAndKeepsHits() {
		hit(newGate())
		clock.now = clock.now.plus(Duration.ofHours(2))

		val restored = newGate()

		assertEquals(GateStatus(GateMode.OPEN, null, 1), restored.status())
		assertEquals(1, restored.execute { 1 })
	}

	@Test
	fun stoppedSurvivesNewInstanceAndResumeIsSaved() {
		val first = newGate()
		repeat(TestGates.DEFAULT_TUNING.maxConsecutiveHits) {
			hit(first)
			clock.now = clock.now.plus(Duration.ofHours(9))
		}

		val second = newGate()
		assertEquals(GateMode.STOPPED, second.status().mode)
		assertEquals(GateMode.STOPPED, store.saved?.mode)

		second.resumeManually()

		assertEquals(GateSnapshot(GateMode.OPEN, null, 0, 0), store.saved)
		assertEquals(GateMode.OPEN, newGate().status().mode)
	}

	@Test
	fun cooldownUsesCurrentSettings() {
		var settings = AppSettings()
		val gate = newGate { GateTuning.of(settings) }
		settings = settings.copy(cooldownBaseMinutes = 10)
		val start = clock.instant()

		hit(gate)

		assertEquals(start.plus(Duration.ofMinutes(10)), gate.status().cooldownUntil)
		assertEquals(Duration.ofMinutes(10), gate.cooldownRemaining())
	}

	@Test
	fun listenerIsNotifiedAndItsFailureIsContained() {
		val gate = newGate()
		val seen = mutableListOf<GateStatus>()
		gate.onChange { error("listener failure") }
		gate.onChange { seen += it }

		hit(gate)

		assertEquals(listOf(GateMode.COOLDOWN), seen.map { it.mode })
	}

	@Test
	fun successesWithoutHitsDoNotWrite() {
		val gate = newGate()
		repeat(3) { assertEquals(1, gate.execute { 1 }) }

		assertEquals(0, store.saves)
	}

	@Test
	fun statusDoesNotWaitForInFlightRequest() {
		val gate = newGate()
		val entered = CountDownLatch(1)
		val release = CountDownLatch(1)
		val worker = thread {
			gate.execute {
				entered.countDown()
				release.await()
			}
		}
		try {
			assertTrue(entered.await(5, TimeUnit.SECONDS))
			assertTimeoutPreemptively(Duration.ofSeconds(1)) {
				assertEquals(GateMode.OPEN, gate.status().mode)
				assertNull(gate.cooldownRemaining())
			}
		} finally {
			release.countDown()
			worker.join(5000)
		}
	}
}
