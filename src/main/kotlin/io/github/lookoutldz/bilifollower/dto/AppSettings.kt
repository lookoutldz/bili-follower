package io.github.lookoutldz.bilifollower.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/**
 * User-adjustable settings. Stored as JSON; fields missing from the stored JSON take these defaults and unknown
 * fields are ignored, so fields can be added or dropped without a migration.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class AppSettings(
	val normalPaceMinSeconds: Int = 3,
	val normalPaceMaxSeconds: Int = 8,
	val nightPaceMinSeconds: Int = 30,
	val nightPaceMaxSeconds: Int = 90,
	val feedLookbackDays: Int = 180,
	val relationWriteCap: Int = 100,
	val cooldownBaseMinutes: Int = 60,
	val cooldownMaxMinutes: Int = 480,
	val maxConsecutiveHits: Int = 5,
)
