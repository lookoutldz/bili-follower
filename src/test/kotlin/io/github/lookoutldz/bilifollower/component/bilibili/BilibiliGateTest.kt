package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.support.TestGates
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.exception.RiskCooldownException
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class BilibiliGateTest {

	private class MutableClock(private var now: Instant) : Clock() {
		override fun getZone() = ZoneOffset.UTC
		override fun withZone(zone: java.time.ZoneId?): Clock = this
		override fun instant(): Instant = now
		fun advance(d: Duration) {
			now = now.plus(d)
		}
	}

	private val clock = MutableClock(Instant.parse("2026-01-01T00:00:00Z"))
	private val sleeps = mutableListOf<Duration>()
	private val gate = TestGates.gate(clock, { d -> sleeps += d; clock.advance(d) })

	private fun hit() = assertFailsWith<RiskControlException> { gate.execute { throw RiskControlException(-412) } }

	@Test
	fun enforcesMinIntervalBetweenCalls() {
		gate.execute { 1 }
		gate.execute { 2 }

		assertEquals(listOf(Duration.ofSeconds(1)), sleeps)
	}

	@Test
	fun backwardsClockJumpWaitsAtMostMinInterval() {
		gate.execute { 1 }
		clock.advance(Duration.ofHours(-1))
		gate.execute { 2 }

		assertEquals(listOf(Duration.ofSeconds(1)), sleeps)
	}

	@Test
	fun firstRiskHitCoolsDownOneHour() {
		val start = clock.instant()
		hit()

		val status = gate.status()
		assertEquals(GateMode.COOLDOWN, status.mode)
		assertEquals(start.plus(Duration.ofHours(1)), status.cooldownUntil)
		assertEquals(1, status.consecutiveHits)
		assertFailsWith<RiskCooldownException> { gate.execute { 1 } }
		assertEquals("ok", gate.execute(exempt = true) { "ok" })
	}

	@Test
	fun backoffDoublesAndCaps() {
		val expected = listOf(1L, 2L, 4L, 8L)
		for (hours in expected) {
			val now = clock.instant()
			hit()
			assertEquals(now.plus(Duration.ofHours(hours)), gate.status().cooldownUntil)
			clock.advance(Duration.ofHours(hours).plusSeconds(1))
		}
	}

	@Test
	fun fifthHitStops() {
		repeat(4) {
			hit()
			clock.advance(Duration.ofHours(9))
		}
		hit()

		assertEquals(GateMode.STOPPED, gate.status().mode)
		clock.advance(Duration.ofHours(100))
		val ex = assertFailsWith<RiskCooldownException> { gate.execute { 1 } }
		assertNull(ex.remaining)

		gate.resumeManually()
		assertEquals(GateStatus(GateMode.OPEN, null, 0), gate.status())
		assertEquals(1, gate.execute { 1 })
	}

	@Test
	fun cooldownExpiryReopens() {
		hit()
		clock.advance(Duration.ofHours(1).plusSeconds(1))

		assertEquals(1, gate.execute { 1 })
		assertEquals(GateMode.OPEN, gate.status().mode)
		assertEquals(1, gate.status().consecutiveHits)
	}

	@Test
	fun cooldownReportsRemaining() {
		hit()
		clock.advance(Duration.ofMinutes(10))

		val ex = assertFailsWith<RiskCooldownException> { gate.execute { 1 } }
		assertEquals(Duration.ofMinutes(50), ex.remaining)
	}

	@Test
	fun otherExceptionsDoNotChangeCounters() {
		hit()
		clock.advance(Duration.ofHours(2))
		assertFailsWith<IllegalStateException> { gate.execute { error("boom") } }

		assertEquals(1, gate.status().consecutiveHits)
		assertEquals(GateMode.OPEN, gate.status().mode)
	}

	@Test
	fun fiftySuccessesResetCounter() {
		hit()
		clock.advance(Duration.ofHours(2))
		repeat(49) { assertEquals(1, gate.execute { 1 }) }
		assertEquals(1, gate.status().consecutiveHits)

		gate.execute { 1 }
		assertEquals(0, gate.status().consecutiveHits)
	}

	@Test
	fun exemptSuccessesDuringCooldownDoNotResetBackoff() {
		hit()
		repeat(60) { assertEquals(1, gate.execute(exempt = true) { 1 }) }
		assertEquals(1, gate.status().consecutiveHits)

		clock.advance(Duration.ofHours(2))
		val now = clock.instant()
		hit()
		assertEquals(2, gate.status().consecutiveHits)
		assertEquals(now.plus(Duration.ofHours(2)), gate.status().cooldownUntil)
	}

	@Test
	fun exemptRiskHitDuringCooldownLeavesStateUnchanged() {
		hit()
		val before = gate.status()

		assertFailsWith<RiskControlException> { gate.execute(exempt = true) { throw RiskControlException(-352) } }

		assertEquals(before, gate.status())
	}

	@Test
	fun exemptSuccessesInOpenModeDoNotResetHits() {
		hit()
		clock.advance(Duration.ofHours(2))
		repeat(60) { assertEquals(1, gate.execute(exempt = true) { 1 }) }

		assertEquals(1, gate.status().consecutiveHits)
	}

	@Test
	fun recordRiskHitCoolsAnOpenGateLikeARequestHit() {
		val start = clock.instant()
		gate.recordRiskHit()

		assertEquals(GateStatus(GateMode.COOLDOWN, start.plus(Duration.ofHours(1)), 1), gate.status())
		assertFailsWith<RiskCooldownException> { gate.execute { 1 } }
	}

	@Test
	fun recordRiskHitDuringCooldownChangesNothing() {
		hit()
		val before = gate.status()

		gate.recordRiskHit()

		assertEquals(before, gate.status())
	}

	@Test
	fun recordRiskHitRespectsStopThreshold() {
		repeat(4) {
			hit()
			clock.advance(Duration.ofHours(9))
		}
		gate.recordRiskHit()

		assertEquals(GateMode.STOPPED, gate.status().mode)
	}
}
