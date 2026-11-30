package io.github.lookoutldz.bilifollower.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

/** Fixed gate parameters; the cooldown ones are user settings (see `GateTuning`). */
@ConfigurationProperties(prefix = "bili-follower.gate")
data class GateProperties(
	val minInterval: Duration = Duration.ofSeconds(1),
	val resetAfterSuccesses: Int = 50,
)
