package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.entity.Setting
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.SettingRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import tools.jackson.databind.ObjectMapper
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@SpringBootTest
class SettingsServiceTest @Autowired constructor(
	private val settings: SettingRepository,
	private val mapper: ObjectMapper,
) {

	@BeforeEach
	fun reset() {
		settings.deleteAll()
	}

	/** A fresh service per test, so its cache starts from what is in the table. */
	private fun service() = SettingsService(settings, mapper)

	@Test
	fun defaultsWhenNothingStored() {
		assertEquals(AppSettings(), service().get())
	}

	@Test
	fun updateThenGetReturnsNewValuesAndPersists() {
		val updated = AppSettings(feedLookbackDays = 30, cooldownBaseMinutes = 10)

		assertEquals(updated, service().update(updated))

		assertEquals(updated, service().get())
	}

	@Test
	fun missingAndUnknownFieldsFallBackToDefaults() {
		settings.save(Setting("app_settings", """{"relationWriteCap":7,"futureField":true}"""))

		assertEquals(AppSettings(relationWriteCap = 7), service().get())
	}

	@Test
	fun unreadableJsonFallsBackToDefaults() {
		settings.save(Setting("app_settings", "{not json"))

		assertEquals(AppSettings(), service().get())
	}

	@Test
	fun minGreaterThanMaxIsRejected() {
		val service = service()
		assertFailsWith<BadRequestException> { service.update(AppSettings(normalPaceMinSeconds = 9, normalPaceMaxSeconds = 8)) }
		assertFailsWith<BadRequestException> { service.update(AppSettings(nightPaceMinSeconds = 91)) }
		assertFailsWith<BadRequestException> { service.update(AppSettings(cooldownBaseMinutes = 481)) }
		assertEquals(AppSettings(), service.get())
	}

	@Test
	fun outOfRangeValuesAreRejected() {
		val service = service()
		assertFailsWith<BadRequestException> { service.update(AppSettings(maxConsecutiveHits = 0)) }
		assertFailsWith<BadRequestException> { service.update(AppSettings(feedLookbackDays = 731)) }
		assertFailsWith<BadRequestException> { service.update(AppSettings(relationWriteCap = 501)) }
		assertFailsWith<BadRequestException> { service.update(AppSettings(normalPaceMinSeconds = 0)) }
	}

	@Test
	fun safetyFloorsAndCeilingsAreEnforced() {
		val service = service()
		fun rejected(s: AppSettings) = assertFailsWith<BadRequestException> { service.update(s) }.message

		assertEquals("请求间隔的最短时间不能少于 2 秒", rejected(AppSettings(normalPaceMinSeconds = 1)))
		assertEquals("请求间隔的最短时间不能少于 2 秒", rejected(AppSettings(nightPaceMinSeconds = 1)))
		assertEquals("首次冷却时长不能少于 10 分钟", rejected(AppSettings(cooldownBaseMinutes = 9)))
		assertEquals("连续触发几次后停止必须在 1 到 10 之间", rejected(AppSettings(maxConsecutiveHits = 11)))
		assertEquals(AppSettings(), service.get())

		val edge = AppSettings(
			normalPaceMinSeconds = 2, normalPaceMaxSeconds = 2, nightPaceMinSeconds = 2, nightPaceMaxSeconds = 2,
			cooldownBaseMinutes = 10, maxConsecutiveHits = 10,
		)
		assertEquals(edge, service.update(edge))
		assertEquals(AppSettings(maxConsecutiveHits = 1), service.update(AppSettings(maxConsecutiveHits = 1)))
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
