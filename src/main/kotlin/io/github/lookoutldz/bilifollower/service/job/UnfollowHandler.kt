package io.github.lookoutldz.bilifollower.service.job

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliRelationApi
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.service.SettingsService
import io.github.lookoutldz.bilifollower.service.UnfollowPersister
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper

/**
 * Unfollows the people on the pending list, one per step. Params: `{"mids": [Long]?}`; without mids the whole list
 * is used. The people are fixed in `prepare`: the pending list in the order added, restricted to the requested mids,
 * cut to the `relationWriteCap` setting. The cursor holds the mid list, the next index and the counts so far.
 *
 * Each step re-checks that the person is still pending (skipped without a request otherwise); the request and the
 * local deletion are never in one transaction. Risk control and other runner-handled errors propagate untouched, so
 * the person stays on the list and the same step is retried.
 */
@Component
class UnfollowHandler(
	private val relation: BilibiliRelationApi,
	private val pending: PendingUnfollowRepository,
	private val persister: UnfollowPersister,
	private val settings: SettingsService,
	private val mapper: ObjectMapper,
) : JobHandler {

	private val log = LoggerFactory.getLogger(javaClass)

	override val type = JobType.UNFOLLOW

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Params(val mids: List<Long>? = null)

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Cursor(
		val mids: List<Long> = emptyList(),
		val index: Int = 0,
		val unfollowed: Int = 0,
		val failed: Int = 0,
		val truncated: Boolean = false,
		val consecutiveFailures: Int = 0,
	)

	override fun prepare(params: String): Prepared {
		val parsed = try {
			if (params.isBlank()) Params() else mapper.readValue(params, Params::class.java)
		} catch (e: JacksonException) {
			throw BadRequestException("任务参数格式不正确")
		}
		val wanted = parsed.mids?.toSet()
		val candidates = pending.findAll()
			.sortedWith(compareBy({ it.addedAt }, { it.mid }))
			.map { it.mid }
			.filter { wanted == null || it in wanted }
		if (candidates.isEmpty()) throw BadRequestException("待取关清单为空")
		val cap = settings.get().relationWriteCap
		val mids = candidates.take(cap)
		val truncated = candidates.size > mids.size
		val message = if (truncated) {
			"本次最多取关 $cap 人，剩余 ${candidates.size - mids.size} 人留在清单中"
		} else {
			"准备取关 ${mids.size} 人"
		}
		return Prepared(mids.size, mapper.writeValueAsString(Cursor(mids, truncated = truncated)), message)
	}

	override fun step(ctx: JobContext): StepOutcome {
		val cursor = mapper.readValue(checkNotNull(ctx.cursor) { "UNFOLLOW job without cursor" }, Cursor::class.java)
		if (cursor.index >= cursor.mids.size) return StepOutcome.Finished(summary(cursor))
		val mid = cursor.mids[cursor.index]

		// Other codes only fail this person, unless too many fail in a row.
		val requested = pending.existsById(mid)
		val attempt = if (requested) PersonAttempt.run(cursor.consecutiveFailures) { unfollow(mid) } else PersonAttempt.SKIPPED
		log.info("Job {} unfollow mid={}: {}", ctx.jobId, mid, attempt.describe())
		attempt.stopMessage?.let { return StepOutcome.Failed(it, failedDelta = 1) }
		val unfollowed = if (requested && attempt.succeeded) 1 else 0
		val failed = if (attempt.succeeded) 0 else 1
		val done = 1 - failed
		val next = cursor.copy(
			index = cursor.index + 1,
			unfollowed = cursor.unfollowed + unfollowed,
			failed = cursor.failed + failed,
			consecutiveFailures = attempt.consecutiveFailures,
		)
		if (next.index >= next.mids.size) return StepOutcome.Finished(summary(next), done, failed)
		return StepOutcome.Progress(mapper.writeValueAsString(next), done, failed, progress(next))
	}

	/** Unfollows [mid] and then deletes the local records; "already not following" counts as success. */
	private fun unfollow(mid: Long) {
		try {
			relation.modify(mid, ACT_UNFOLLOW)
		} catch (e: BilibiliApiException) {
			if (e.code !in ALREADY_NOT_FOLLOWING_CODES) throw e
		}
		persister.remove(mid)
	}

	// A truncated job keeps the message from prepare, which explains why people remain on the list.
	private fun progress(c: Cursor): String? = if (c.truncated) null else "已处理 ${c.index}/${c.mids.size} 人"

	private fun summary(c: Cursor): String? {
		if (c.truncated) return null
		return "已取关 ${c.unfollowed} 人" + if (c.failed > 0) "，失败 ${c.failed} 人" else ""
	}

	private companion object {
		const val ACT_UNFOLLOW = 2

		/**
		 * Business codes meaning the target is not (or no longer) followed. TODO(Task 12): verify 22104 and 22105
		 * against a real account; until then they are taken from public API documentation.
		 */
		val ALREADY_NOT_FOLLOWING_CODES = setOf(22104, 22105)
	}
}
