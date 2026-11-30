package io.github.lookoutldz.bilifollower.service.job

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.service.UploadsService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper

/**
 * Checks the recent uploads of one person per step. Params: `{"mids": [Long]?}`; without mids the default targets of
 * [UploadsService.defaultTargets] are used. At most [MAX_PEOPLE] people per job. The cursor holds the mid list and
 * the index of the next person.
 */
@Component
class FetchUploadsHandler(
	private val uploads: UploadsService,
	private val followers: FollowerRepository,
	private val mapper: ObjectMapper,
) : JobHandler {

	private val log = LoggerFactory.getLogger(javaClass)

	override val type = JobType.FETCH_UPLOADS

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Params(val mids: List<Long>? = null)

	@JsonIgnoreProperties(ignoreUnknown = true)
	private data class Cursor(val mids: List<Long> = emptyList(), val index: Int = 0, val consecutiveFailures: Int = 0)

	override fun prepare(params: String): Prepared {
		val parsed = try {
			if (params.isBlank()) Params() else mapper.readValue(params, Params::class.java)
		} catch (e: JacksonException) {
			throw BadRequestException("任务参数格式不正确")
		}
		val all = (parsed.mids ?: uploads.defaultTargets()).distinct()
		if (all.isEmpty()) throw BadRequestException("没有需要检查的人")
		val mids = all.take(MAX_PEOPLE)
		val message = if (all.size > mids.size) {
			"共 ${all.size} 人，本次只检查前 $MAX_PEOPLE 人，其余请稍后再次运行"
		} else {
			"准备检查 ${mids.size} 位 UP 主的最近投稿"
		}
		return Prepared(mids.size, mapper.writeValueAsString(Cursor(mids, 0)), message)
	}

	override fun step(ctx: JobContext): StepOutcome {
		val cursor = mapper.readValue(checkNotNull(ctx.cursor) { "FETCH_UPLOADS job without cursor" }, Cursor::class.java)
		if (cursor.index >= cursor.mids.size) return StepOutcome.Finished("没有需要检查的人")
		val mid = cursor.mids[cursor.index]

		// Other codes (e.g. the user no longer exists) only fail this person, unless too many fail in a row.
		val attempt = if (followers.existsById(mid)) {
			PersonAttempt.run(cursor.consecutiveFailures) { uploads.check(mid) }
		} else {
			PersonAttempt.SKIPPED
		}
		log.info("Job {} uploads check mid={}: {}", ctx.jobId, mid, attempt.describe())
		attempt.stopMessage?.let { return StepOutcome.Failed(it, failedDelta = 1) }
		val done = if (attempt.succeeded) 1 else 0
		val failed = 1 - done
		val next = cursor.index + 1
		if (next >= cursor.mids.size) return StepOutcome.Finished("已检查 ${cursor.mids.size} 位 UP 主的最近投稿", done, failed)
		return StepOutcome.Progress(
			mapper.writeValueAsString(Cursor(cursor.mids, next, attempt.consecutiveFailures)), done, failed,
			"已检查 $next/${cursor.mids.size} 位 UP 主",
		)
	}

	private companion object {
		const val MAX_PEOPLE = 500
	}
}
