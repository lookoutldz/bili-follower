package io.github.lookoutldz.bilifollower.support

import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.service.job.JobContext
import io.github.lookoutldz.bilifollower.service.job.JobHandler
import io.github.lookoutldz.bilifollower.service.job.Prepared
import io.github.lookoutldz.bilifollower.service.job.StepOutcome
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import tools.jackson.databind.ObjectMapper

/**
 * Registers a [JobHandler] bean for [JobType.FOLLOW_IMPORT] whose `prepare` requires a `mids` array and sets
 * `total` to its size. Replace the type here once a real FOLLOW_IMPORT handler exists (Plan 2 Task 8).
 */
@TestConfiguration
class TestJobHandlerConfig {

	@Bean
	fun testJobHandler(mapper: ObjectMapper): JobHandler = object : JobHandler {
		override val type = JobType.FOLLOW_IMPORT

		override fun prepare(params: String): Prepared {
			val mids = mapper.readTree(params).get("mids")
			if (mids == null || !mids.isArray) throw BadRequestException("缺少 mids")
			return Prepared(total = mids.size(), cursor = "0")
		}

		override fun step(ctx: JobContext): StepOutcome = StepOutcome.Finished()
	}
}
