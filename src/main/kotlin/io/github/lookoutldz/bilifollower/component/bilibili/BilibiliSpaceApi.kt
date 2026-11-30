package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliArcSearch
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import org.springframework.core.ParameterizedTypeReference
import org.springframework.stereotype.Component
import java.time.Instant

/** A user's space (uploads) endpoints. WBI-signed and not exempt from the gate. */
@Component
class BilibiliSpaceApi(private val http: BilibiliHttp, private val wbiKeys: WbiKeyProvider) {

	/** The [count] most recent uploads of [mid], newest first. */
	fun recentUploads(mid: Long, count: Int = 5): List<FeedVideo> {
		val params = mapOf(
			"mid" to mid, "ps" to count, "pn" to 1, "order" to "pubdate", "platform" to "web",
			"web_location" to WEB_LOCATION,
		) + DM_PARAMS
		val data = try {
			http.get(ARC_SEARCH, params, ARC_TYPE, wbi = true)
		} catch (e: BilibiliApiException) {
			if (e.code == SIGNATURE_FAILED) wbiKeys.invalidate()
			throw e
		}
		return data.list.vlist.mapNotNull { v ->
			val bvid = v.bvid?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
			FeedVideo(mid, bvid, v.title, httpsCover(v.pic), Instant.ofEpochSecond(v.created), DurationText.toSeconds(v.length))
		}
	}

	private fun httpsCover(url: String): String = if (url.startsWith("//")) "https:$url" else url

	private companion object {
		const val ARC_SEARCH = "https://api.bilibili.com/x/space/wbi/arc/search"
		const val WEB_LOCATION = "1550101"

		/** Bilibili code for a rejected WBI signature. */
		const val SIGNATURE_FAILED = -403

		/**
		 * Browser fingerprint parameters the endpoint expects. Best-effort values; adjust here after verifying
		 * with a real account (Task 12).
		 */
		val DM_PARAMS: Map<String, String> = mapOf(
			"dm_img_list" to "[]",
			"dm_img_str" to "V2ViR0wgMS4wIChPcGVuR0wgRVMgMi4wIENocm9taXVtKQ",
			"dm_cover_img_str" to "QU5HTEUgKE5WSURJQSwgTlZJRElBIEdlRm9yY2UgUlRYIDMwNjAgKDB4MDAwMDI1MDQpIERpcmVjdDNEMTEgdnNfNV8wIHBzXzVfMCwgRDNEMTEpR29vZ2xlIEluYy4gKE5WSURJQS",
			"dm_img_inter" to """{"ds":[],"wh":[0,0,0],"of":[0,0,0]}""",
		)
		val ARC_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliArcSearch>>() {}
	}
}
