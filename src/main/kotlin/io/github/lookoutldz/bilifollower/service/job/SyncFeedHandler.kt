package io.github.lookoutldz.bilifollower.service.job

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliFeedApi
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.service.SettingsService
import io.github.lookoutldz.bilifollower.service.VideoPersister
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Walks the followings video feed page by page back to `now - lookbackDays`, storing videos and then flagging
 * followers that never appeared as quiet. Bilibili only serves a limited history: when the feed runs out before the
 * cutoff, only the span it covered (back to its oldest item) is used for quiet marking. Params: `{"lookbackDays": Int?}`. Each step is one request plus one short
 * transaction; the walk is never inside a transaction.
 */
@Component
class SyncFeedHandler(
	private val feed: BilibiliFeedApi,
	private val persister: VideoPersister,
	private val settings: SettingsService,
	private val mapper: ObjectMapper,
	private val clock: Clock,
) : JobHandler {

	private val log = LoggerFactory.getLogger(javaClass)

	override val type = JobType.SYNC_FEED

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Params(val lookbackDays: Int? = null)

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Cursor(
		val offset: String? = null,
		val page: Int = 1,
		val cutoff: Long = 0,
		/** mid → epoch second of the newest video seen so far. */
		val latest: Map<Long, Long> = emptyMap(),
		/** Epoch second of the oldest item (video or not) seen so far; null before any. */
		val oldestSeen: Long? = null,
		val videos: Int = 0,
		val emptyPages: Int = 0,
	)

	override fun prepare(params: String): Prepared {
		val parsed = try {
			if (params.isBlank()) Params() else mapper.readValue(params, Params::class.java)
		} catch (e: JacksonException) {
			throw BadRequestException("任务参数格式不正确")
		}
		val days = parsed.lookbackDays ?: settings.get().feedLookbackDays
		if (days < 1) throw BadRequestException("回看天数必须大于等于 1")
		val cutoff = clock.instant().minus(Duration.ofDays(days.toLong()))
		return Prepared(
			total = null,
			cursor = mapper.writeValueAsString(Cursor(null, 1, cutoff.epochSecond)),
			message = "正在获取最近 $days 天的关注动态",
		)
	}

	override fun step(ctx: JobContext): StepOutcome {
		val cursor = mapper.readValue(checkNotNull(ctx.cursor) { "SYNC_FEED job without cursor" }, Cursor::class.java)
		val cutoff = Instant.ofEpochSecond(cursor.cutoff)

		val page = feed.page(cursor.offset, cursor.page)
		log.info(
			"Job {} feed page {}: items={}, videos={}, has_more={}, next offset={}, oldest={}, newest={}",
			ctx.jobId, cursor.page, page.itemCount, page.videos.size, page.hasMore,
			if (page.offset.isNullOrBlank()) "none" else "present", day(page.oldestPubAt), day(page.newestPubAt),
		)
		persister.saveVideos(page.videos, VideoSource.FEED)
		val latest = LinkedHashMap(cursor.latest).apply {
			for (v in page.videos) merge(v.mid, v.pubAt.epochSecond, ::maxOf)
		}
		val oldestSeen = listOfNotNull(cursor.oldestSeen, page.oldestPubAt?.epochSecond).minOrNull()
		val done = page.videos.size
		val total = cursor.videos + done

		val hasMore = page.hasMore ?: return failed(ctx, "动态流返回异常（缺少 has_more），已停止", done)
		if (page.oldestPubAt?.isBefore(cutoff) == true) {
			// The walk covered everything back to the cutoff.
			// A feed without a single video says nothing about who is quiet (e.g. a broken or restricted feed).
			if (total == 0) return finished(ctx, "cutoff reached, no videos", "动态流中没有视频，未标记长期未更新的人", done)
			val seen = seenSince(latest, cutoff)
			persister.markQuietSince(cutoff, seen)
			return finished(ctx, "cutoff reached", "已获取 $total 个视频（覆盖 ${seen.size} 位 UP 主）", done)
		}
		if (!hasMore) {
			// Bilibili caps how far back the feed goes: only claim what the walk actually covered.
			if (total == 0 || oldestSeen == null) {
				return finished(ctx, "feed exhausted, no videos", "动态流中没有视频，未标记长期未更新的人", done)
			}
			val since = Instant.ofEpochSecond(oldestSeen)
			val seen = seenSince(latest, since)
			if (since.isAfter(clock.instant().minus(MIN_COVERAGE))) {
				return finished(
					ctx,
					"feed exhausted at ${day(since)}, coverage too short",
					"已获取 $total 个视频（覆盖 ${seen.size} 位 UP 主）。B 站动态流只覆盖到 ${day(since)}，覆盖时间太短，未标记长期未更新的人，更早的投稿需用「补全活跃度未知的人」查询",
					done,
				)
			}
			persister.markQuietSince(since, seen)
			return finished(
				ctx,
				"feed exhausted at ${day(since)}",
				"已获取 $total 个视频（覆盖 ${seen.size} 位 UP 主）。B 站动态流只能回溯到 ${day(since)}，更早的投稿需用「补全活跃度未知的人」查询",
				done,
			)
		}
		// hasMore without a usable next offset (or repeated empty pages) would re-request the same pages: stop, don't mark.
		val empty = page.videos.isEmpty() && page.oldestPubAt == null
		val emptyPages = if (empty) cursor.emptyPages + 1 else 0
		if (page.offset.isNullOrBlank() || emptyPages >= 2) {
			return failed(ctx, "动态流分页异常，已提前结束", done)
		}
		val seenSoFar = seenSince(latest, cutoff).size
		if (cursor.page >= MAX_PAGES) {
			return finished(
				ctx, "page cap", "已获取 $total 个视频，已达到 $MAX_PAGES 页上限，未标记长期未更新的人", done,
			)
		}
		val next = Cursor(page.offset, cursor.page + 1, cursor.cutoff, latest, oldestSeen, total, emptyPages)
		return StepOutcome.Progress(mapper.writeValueAsString(next), done, 0, "已获取 $total 个视频（覆盖 $seenSoFar 位 UP 主）")
	}

	/** Mids with a video at or after [since]. */
	private fun seenSince(latest: Map<Long, Long>, since: Instant): Set<Long> =
		latest.filterValues { it >= since.epochSecond }.keys

	private fun day(t: Instant?): String = t?.atZone(ZONE)?.toLocalDate()?.toString() ?: "-"

	private fun finished(ctx: JobContext, reason: String, message: String, done: Int): StepOutcome {
		log.info("Job {} feed walk finished: {}", ctx.jobId, reason)
		return StepOutcome.Finished(message, done)
	}

	private fun failed(ctx: JobContext, message: String, done: Int): StepOutcome {
		log.warn("Job {} feed walk stopped: anomaly ({})", ctx.jobId, message)
		return StepOutcome.Failed(message, done)
	}

	private companion object {
		const val MAX_PAGES = 200

		/** A feed that runs out covering less than this says too little about who is quiet. */
		val MIN_COVERAGE: Duration = Duration.ofDays(3)

		/** Bilibili's time zone; dates shown to the user are in it. */
		val ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
	}
}
