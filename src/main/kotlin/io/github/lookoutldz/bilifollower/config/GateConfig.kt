package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateStateStore
import io.github.lookoutldz.bilifollower.component.bilibili.GateTuning
import io.github.lookoutldz.bilifollower.service.SettingsService
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
@EnableConfigurationProperties(GateProperties::class)
class GateConfig {

	/** Restores the saved gate state on creation; cooldown parameters follow the current settings. */
	@Bean
	fun bilibiliGate(props: GateProperties, store: GateStateStore, settings: SettingsService): BilibiliGate =
		BilibiliGate(Clock.systemUTC(), { Thread.sleep(it) }, props, { GateTuning.of(settings.get()) }, store)
}
