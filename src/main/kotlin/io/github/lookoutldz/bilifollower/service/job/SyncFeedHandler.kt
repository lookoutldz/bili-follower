package io.github.lookoutldz.bilifollower.service.job

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliFeedApi
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.service.SettingsService
import io.github.lookoutldz.bilifollower.service.VideoPersister
import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Walks the followings video feed page by page back to `now - lookbackDays`, storing videos and then flagging
 * followers that never appeared as quiet. Params: `{"lookbackDays": Int?}`. Each step is one request plus one short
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

	override val type = JobType.SYNC_FEED

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Params(val lookbackDays: Int? = null)

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Cursor(
		val offset: String? = null,
		val page: Int = 1,
		val cutoff: Long = 0,
		val seen: List<Long> = emptyList(),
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
		persister.saveVideos(page.videos, VideoSource.FEED)
		val seen = LinkedHashSet(cursor.seen).apply { addAll(page.videos.filter { !it.pubAt.isBefore(cutoff) }.map { it.mid }) }
		val done = page.videos.size
		val total = cursor.videos + done

		val reachedCutoff = page.oldestPubAt?.isBefore(cutoff) == true
		if (!page.hasMore || reachedCutoff) {
			// A feed without a single video says nothing about who is quiet (e.g. a broken or restricted feed).
			if (total == 0) return StepOutcome.Finished("动态流中没有视频，未标记长期未更新的人", done)
			persister.markQuietSince(cutoff, seen)
			return StepOutcome.Finished("已获取 $total 个视频（覆盖 ${seen.size} 位 UP 主）", done)
		}
		// hasMore without a usable next offset (or repeated empty pages) would re-request the same pages: stop, don't mark.
		val empty = page.videos.isEmpty() && page.oldestPubAt == null
		val emptyPages = if (empty) cursor.emptyPages + 1 else 0
		if (page.offset.isNullOrBlank() || emptyPages >= 2) {
			return StepOutcome.Finished("动态流分页异常，已提前结束", done)
		}
		if (cursor.page >= MAX_PAGES) {
			return StepOutcome.Finished("已获取 $total 个视频，已达到 $MAX_PAGES 页上限，未标记长期未更新的人", done)
		}
		val next = Cursor(page.offset, cursor.page + 1, cursor.cutoff, seen.toList(), total, emptyPages)
		return StepOutcome.Progress(mapper.writeValueAsString(next), done, 0, "已获取 $total 个视频（覆盖 ${seen.size} 位 UP 主）")
	}

	private companion object {
		const val MAX_PAGES = 200
	}
}
