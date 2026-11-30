package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.entity.Setting
import io.github.lookoutldz.bilifollower.repository.SettingRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper

/** [GateStateStore] on the `setting` row `gate_state` (JSON). */
@Component
class SettingGateStateStore(
	private val settings: SettingRepository,
	private val mapper: ObjectMapper,
) : GateStateStore {

	private val log = LoggerFactory.getLogger(javaClass)

	override fun load(): GateSnapshot? {
		val json = settings.findById(KEY).map { it.value }.orElse(null) ?: return null
		return try {
			mapper.readValue(json, GateSnapshot::class.java)
		} catch (e: JacksonException) {
			log.warn("Ignoring unreadable gate state: {}", e.originalMessage)
			null
		}
	}

	/** Its own short transaction; gate calls are never made inside a transaction. */
	@Transactional
	override fun save(snapshot: GateSnapshot) {
		settings.save(Setting(KEY, mapper.writeValueAsString(snapshot)))
	}

	private companion object {
		const val KEY = "gate_state"
	}
}
