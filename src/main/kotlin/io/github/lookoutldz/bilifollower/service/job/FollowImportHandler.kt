package io.github.lookoutldz.bilifollower.service.job

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliRelationApi
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.service.SettingsService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper

/**
 * Follows the people in an imported file, one per step. Params: `{"mids": [Long]}` (1 to 500). `prepare` dedupes the
 * mids, drops people already followed locally and cuts the rest to the `relationWriteCap` setting; each step skips a
 * person who became followed locally in the meantime (a sync ran) without sending a request.
 *
 * The local `follower` table is never written here: the next sync picks the new followings up.
 */
@Component
class FollowImportHandler(
	private val relation: BilibiliRelationApi,
	private val followers: FollowerRepository,
	private val settings: SettingsService,
	private val mapper: ObjectMapper,
) : JobHandler {

	private val log = LoggerFactory.getLogger(javaClass)

	override val type = JobType.FOLLOW_IMPORT

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Params(val mids: List<Long>? = null)

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Cursor(
		val mids: List<Long> = emptyList(),
		val index: Int = 0,
		val followed: Int = 0,
		val failed: Int = 0,
		val truncated: Boolean = false,
		val consecutiveFailures: Int = 0,
	)

	override fun prepare(params: String): Prepared {
		val parsed = try {
			mapper.readValue(params, Params::class.java)
		} catch (e: JacksonException) {
			throw BadRequestException("任务参数格式不正确")
		}
		val requested = parsed.mids ?: throw BadRequestException("缺少 mids")
		if (requested.size > MAX_MIDS) throw BadRequestException("一次最多导入 $MAX_MIDS 人")
		if (requested.any { it <= 0 }) throw BadRequestException("任务参数格式不正确")
		val distinct = requested.distinct()
		val followed = followers.findAllById(distinct).mapTo(HashSet()) { it.mid }
		val candidates = distinct.filter { it !in followed }
		val skipped = distinct.size - candidates.size
		if (candidates.isEmpty()) throw BadRequestException("没有需要关注的人")
		val cap = settings.get().relationWriteCap
		val mids = candidates.take(cap)
		val truncated = candidates.size > mids.size
		val base = if (truncated) "本次最多关注 $cap 人，剩余 ${candidates.size - mids.size} 人未处理" else "准备关注 ${mids.size} 人"
		val message = if (skipped > 0) "$base（$skipped 人已关注，已跳过）" else base
		return Prepared(mids.size, mapper.writeValueAsString(Cursor(mids, truncated = truncated)), message)
	}

	override fun step(ctx: JobContext): StepOutcome {
		val cursor = mapper.readValue(checkNotNull(ctx.cursor) { "FOLLOW_IMPORT job without cursor" }, Cursor::class.java)
		if (cursor.index >= cursor.mids.size) return StepOutcome.Finished(summary(cursor))
		val mid = cursor.mids[cursor.index]

		// Other codes only fail this person, unless too many fail in a row.
		val requested = !followers.existsById(mid)
		val attempt = if (requested) PersonAttempt.run(cursor.consecutiveFailures) { follow(mid) } else PersonAttempt.SKIPPED
		log.info("Job {} follow mid={}: {}", ctx.jobId, mid, attempt.describe())
		attempt.stopMessage?.let { return StepOutcome.Failed(it, failedDelta = 1) }
		val followed = if (requested && attempt.succeeded) 1 else 0
		val failed = if (attempt.succeeded) 0 else 1
		val done = 1 - failed
		val next = cursor.copy(
			index = cursor.index + 1,
			followed = cursor.followed + followed,
			failed = cursor.failed + failed,
			consecutiveFailures = attempt.consecutiveFailures,
		)
		if (next.index >= next.mids.size) return StepOutcome.Finished(summary(next), done, failed)
		return StepOutcome.Progress(mapper.writeValueAsString(next), done, failed, progress(next))
	}

	/** Follows [mid]; "already following" counts as success. */
	private fun follow(mid: Long) {
		try {
			relation.modify(mid, ACT_FOLLOW)
		} catch (e: BilibiliApiException) {
			if (e.code != ALREADY_FOLLOWING_CODE) throw e
		}
	}

	// A truncated job keeps the message from prepare, which explains why people were left out.
	private fun progress(c: Cursor): String? = if (c.truncated) null else "已处理 ${c.index}/${c.mids.size} 人"

	private fun summary(c: Cursor): String? {
		if (c.truncated) return null
		return "已关注 ${c.followed} 人，完成后请点「同步」" + if (c.failed > 0) "，失败 ${c.failed} 人" else ""
	}

	private companion object {
		const val MAX_MIDS = 500
		const val ACT_FOLLOW = 1

		/** Business code for "already following". TODO(Task 12): verify 22014 against a real account. */
		const val ALREADY_FOLLOWING_CODE = 22014
	}
}
