package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliFeedItem
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliFeedPage
import org.springframework.core.ParameterizedTypeReference
import org.springframework.stereotype.Component
import java.time.Instant

/** Followings dynamic feed, video type only. Not exempt from the gate. */
@Component
class BilibiliFeedApi(private val http: BilibiliHttp) {

	/** [page] starts at 1; [offset] is null for the first page and otherwise the value returned by the previous page. */
	fun page(offset: String?, page: Int): FeedPage {
		val data = http.get(
			FEED,
			mapOf("type" to "video", "timezone_offset" to -480, "page" to page, "offset" to offset),
			FEED_TYPE,
		)
		val videos = data.items.mapNotNull(::toVideo)
		val oldest = data.items.mapNotNull { it.modules?.author?.pubTs }.minOrNull()?.let(Instant::ofEpochSecond)
		return FeedPage(videos, data.offset?.takeIf { it.isNotEmpty() }, data.hasMore, oldest)
	}

	private fun toVideo(item: BiliFeedItem): FeedVideo? {
		val modules = item.modules ?: return null
		val major = modules.dynamic?.major ?: return null
		if (major.type != ARCHIVE) return null
		val archive = major.archive ?: return null
		val bvid = archive.bvid?.takeIf { it.isNotBlank() } ?: return null
		val mid = modules.author?.mid ?: return null
		val pubTs = modules.author.pubTs ?: return null
		return FeedVideo(mid, bvid, archive.title, archive.cover, Instant.ofEpochSecond(pubTs), parseDuration(archive.durationText))
	}

	/** `"12:34"` or `"1:02:03"` to seconds; 0 when unparseable. */
	internal fun parseDuration(text: String?): Int {
		val parts = text?.trim()?.split(':')?.map { it.toIntOrNull() ?: return 0 } ?: return 0
		if (parts.size !in 2..3 || parts.any { it < 0 }) return 0
		return parts.fold(0) { acc, p -> acc * 60 + p }
	}

	private companion object {
		const val FEED = "https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all"
		const val ARCHIVE = "MAJOR_TYPE_ARCHIVE"
		val FEED_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliFeedPage>>() {}
	}
}
