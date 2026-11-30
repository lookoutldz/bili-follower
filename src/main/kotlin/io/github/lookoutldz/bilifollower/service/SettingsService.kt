package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.entity.Setting
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.SettingRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper

/**
 * Reads and validates [AppSettings] (`setting` row `app_settings`, JSON). The row is read once on creation and
 * cached, so [get] never touches the database; this service is the only writer of the row.
 */
@Service
class SettingsService(
	private val settings: SettingRepository,
	private val mapper: ObjectMapper,
) {

	private val log = LoggerFactory.getLogger(javaClass)

	@Volatile
	private var cached: AppSettings = load()

	fun get(): AppSettings = cached

	fun update(s: AppSettings): AppSettings {
		validate(s)
		settings.save(Setting(KEY, mapper.writeValueAsString(s)))
		cached = s
		return s
	}

	private fun load(): AppSettings {
		val json = settings.findById(KEY).map { it.value }.orElse(null) ?: return AppSettings()
		return try {
			mapper.readValue(json, AppSettings::class.java)
		} catch (e: JacksonException) {
			log.warn("Ignoring unreadable app settings, using defaults: {}", e.originalMessage)
			AppSettings()
		}
	}

	private fun validate(s: AppSettings) {
		val all = listOf(
			s.normalPaceMinSeconds, s.normalPaceMaxSeconds, s.nightPaceMinSeconds, s.nightPaceMaxSeconds,
			s.feedLookbackDays, s.relationWriteCap, s.cooldownBaseMinutes, s.cooldownMaxMinutes, s.maxConsecutiveHits,
		)
		ensure(all.all { it >= 1 }) { "所有设置值都必须大于等于 1" }
		ensure(s.normalPaceMinSeconds <= s.normalPaceMaxSeconds) { "日间请求间隔的最小值不能大于最大值" }
		ensure(s.nightPaceMinSeconds <= s.nightPaceMaxSeconds) { "夜间请求间隔的最小值不能大于最大值" }
		ensure(s.feedLookbackDays <= MAX_FEED_LOOKBACK_DAYS) { "视频回看天数必须在 1 到 $MAX_FEED_LOOKBACK_DAYS 之间" }
		ensure(s.relationWriteCap <= MAX_RELATION_WRITE_CAP) { "关注/取关上限必须在 1 到 $MAX_RELATION_WRITE_CAP 之间" }
		ensure(s.cooldownBaseMinutes <= s.cooldownMaxMinutes) { "冷却基础时长不能大于冷却最长时长" }
	}

	private inline fun ensure(ok: Boolean, message: () -> String) {
		if (!ok) throw BadRequestException(message())
	}

	private companion object {
		const val KEY = "app_settings"
		const val MAX_FEED_LOOKBACK_DAYS = 730
		const val MAX_RELATION_WRITE_CAP = 500
	}
}
