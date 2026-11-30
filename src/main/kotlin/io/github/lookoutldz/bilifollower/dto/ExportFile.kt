package io.github.lookoutldz.bilifollower.dto

import java.time.Instant

/** The export document; [format] identifies the schema version so that imports can recognise it. */
data class ExportFile(
	val format: String = FORMAT,
	val exportedAt: Instant,
	val followings: List<ExportItem>,
) {
	companion object {
		const val FORMAT = "bili-follower/v1"
		const val FORMAT_PREFIX = "bili-follower/"
	}
}
