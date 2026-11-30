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
		val times = data.items.mapNotNull { it.modules?.author?.pubTs }
		return FeedPage(
			videos = videos,
			offset = data.offset?.takeIf { it.isNotEmpty() },
			hasMore = data.hasMore,
			oldestPubAt = times.minOrNull()?.let(Instant::ofEpochSecond),
			newestPubAt = times.maxOrNull()?.let(Instant::ofEpochSecond),
			itemCount = data.items.size,
		)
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

	internal fun parseDuration(text: String?): Int = DurationText.toSeconds(text)

	private companion object {
		const val FEED = "https://api.bilibili.com/x/polymer/web-dynamic/v1/feed/all"
		const val ARCHIVE = "MAJOR_TYPE_ARCHIVE"
		val FEED_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliFeedPage>>() {}
	}
}
