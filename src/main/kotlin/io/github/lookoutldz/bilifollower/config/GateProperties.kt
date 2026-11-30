package io.github.lookoutldz.bilifollower.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "bili-follower.gate")
data class GateProperties(
	val minInterval: Duration = Duration.ofSeconds(1),
	val baseCooldown: Duration = Duration.ofHours(1),
	val maxCooldown: Duration = Duration.ofHours(8),
	val maxConsecutiveHits: Int = 5,
	val resetAfterSuccesses: Int = 50,
)
