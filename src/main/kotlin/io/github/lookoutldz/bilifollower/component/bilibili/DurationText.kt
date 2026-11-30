package io.github.lookoutldz.bilifollower.component.bilibili

/** Parses Bilibili duration texts. */
internal object DurationText {
	/** `"12:34"` or `"1:02:03"` to seconds; 0 when unparseable. */
	fun toSeconds(text: String?): Int {
		val parts = text?.trim()?.split(':')?.map { it.toIntOrNull() ?: return 0 } ?: return 0
		if (parts.size !in 2..3 || parts.any { it < 0 }) return 0
		return parts.fold(0) { acc, p -> acc * 60 + p }
	}
}
