package io.github.lookoutldz.bilifollower.component.ui

import io.github.lookoutldz.bilifollower.component.ApplicationShutdown
import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CloseGuardTest {

	private var quits = 0
	private var asks = 0

	private fun guard(active: Boolean) = CloseGuard({ active }, { quits++ })

	private fun confirm(answer: Boolean): () -> Boolean = {
		asks++
		answer
	}

	@Test
	fun noActiveJobQuitsWithoutAsking() {
		guard(false).requestClose(confirm(true))

		assertEquals(1, quits)
		assertEquals(0, asks)
	}

	@Test
	fun activeJobAsksAndQuitsOnConfirm() {
		guard(true).requestClose(confirm(true))

		assertEquals(1, asks)
		assertEquals(1, quits)
	}

	@Test
	fun activeJobAsksAndStaysOnCancel() {
		guard(true).requestClose(confirm(false))

		assertEquals(1, asks)
		assertEquals(0, quits)
	}

	@Test
	fun failedJobQueryAsksAndQuitsOnConfirm() {
		val guard = CloseGuard({ error("database is locked") }, { quits++ })

		val quitting = guard.requestClose(confirm(true))

		assertEquals(1, asks)
		assertEquals(1, quits)
		assertTrue(quitting)
	}

	@Test
	fun failedJobQueryAsksAndStaysOnCancel() {
		val guard = CloseGuard({ error("database is locked") }, { quits++ })

		val quitting = guard.requestClose(confirm(false))

		assertEquals(1, asks)
		assertEquals(0, quits)
		assertFalse(quitting)
	}

	@Test
	fun reportsWhetherItQuits() {
		assertTrue(guard(false).requestClose(confirm(true)))
		assertTrue(guard(true).requestClose(confirm(true)))
		assertFalse(guard(true).requestClose(confirm(false)))
	}

	@Test
	fun cooldownJobAlsoAsks() {
		val jobs = mock(JobRepository::class.java)
		`when`(jobs.findByStatusIn(listOf(JobStatus.RUNNING, JobStatus.COOLDOWN))).thenReturn(listOf(mock(Job::class.java)))

		CloseGuard(jobs, mock(ApplicationShutdown::class.java)).requestClose(confirm(false))

		assertEquals(1, asks)
	}
}
