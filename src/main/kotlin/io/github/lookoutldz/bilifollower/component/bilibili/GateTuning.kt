package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.dto.AppSettings
import java.time.Duration

/** Cooldown parameters of [BilibiliGate], read anew for every gated call so settings changes apply at once. */
data class GateTuning(val baseCooldown: Duration, val maxCooldown: Duration, val maxConsecutiveHits: Int) {
	companion object {
		fun of(settings: AppSettings): GateTuning = GateTuning(
			Duration.ofMinutes(settings.cooldownBaseMinutes.toLong()),
			Duration.ofMinutes(settings.cooldownMaxMinutes.toLong()),
			settings.maxConsecutiveHits,
		)
	}
}
