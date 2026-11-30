package io.github.lookoutldz.bilifollower.component

import io.github.lookoutldz.bilifollower.component.events.EventHub
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.support.TestGates
import io.github.lookoutldz.bilifollower.support.TestJobs
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.util.concurrent.ScheduledThreadPoolExecutor
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KeepAwakeTest {

	private class FakeProcess : Process() {
		var destroyed = false
		override fun getOutputStream(): OutputStream = OutputStream.nullOutputStream()
		override fun getInputStream(): InputStream = InputStream.nullInputStream()
		override fun getErrorStream(): InputStream = InputStream.nullInputStream()
		override fun waitFor(): Int = 0
		override fun exitValue(): Int = 0
		override fun isAlive(): Boolean = !destroyed
		override fun destroy() {
			destroyed = true
		}
	}

	private val commands = mutableListOf<List<String>>()
	private val processes = mutableListOf<FakeProcess>()
	private var jobs = listOf(TestJobs.job(1, JobStatus.RUNNING))
	private val scheduler = ScheduledThreadPoolExecutor(1)
	private val clock = Clock.systemUTC()
	private val hub = EventHub(TestGates.gate(clock), TestJobs.repository { jobs }, JsonMapper.builder().build(), clock, scheduler)

	private fun keepAwake(isMac: Boolean = true, launcher: ProcessLauncher = ProcessLauncher { cmd ->
		commands += cmd
		FakeProcess().also { processes += it }
	}) = KeepAwake(hub, TestJobs.repository { jobs }, launcher, { isMac }).also { it.start() }

	private fun emit(id: Long, status: JobStatus) = hub.jobChanged(TestJobs.response(id, status))

	@Test
	fun startsOnceWithPidWhileJobsActive() {
		keepAwake()

		emit(1, JobStatus.RUNNING)
		emit(1, JobStatus.RUNNING)
		emit(1, JobStatus.COOLDOWN)

		assertEquals(listOf(listOf("caffeinate", "-i", "-w", ProcessHandle.current().pid().toString())), commands)
	}

	@Test
	fun destroysWhenNoActiveJobRemains() {
		keepAwake()
		emit(1, JobStatus.RUNNING)

		jobs = listOf(TestJobs.job(1, JobStatus.DONE))
		emit(1, JobStatus.DONE)

		assertTrue(processes.single().destroyed)
	}

	@Test
	fun keepsRunningWhileAnotherJobIsStillActive() {
		keepAwake()
		emit(1, JobStatus.RUNNING)

		jobs = listOf(TestJobs.job(1, JobStatus.DONE), TestJobs.job(2, JobStatus.COOLDOWN))
		emit(1, JobStatus.DONE)

		assertFalse(processes.single().destroyed)
	}

	@Test
	fun doesNothingOffMac() {
		keepAwake(isMac = false)

		emit(1, JobStatus.RUNNING)

		assertTrue(commands.isEmpty())
	}

	@Test
	fun launchFailureIsSwallowedAndRetriedLater() {
		var calls = 0
		keepAwake(launcher = { calls++; throw IOException("no caffeinate") })

		emit(1, JobStatus.RUNNING)
		emit(1, JobStatus.RUNNING)

		assertEquals(2, calls)
	}
}
