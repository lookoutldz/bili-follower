package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.ExecuteUnfollowRequest
import io.github.lookoutldz.bilifollower.dto.FollowerCardResponse
import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.dto.MidsRequest
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.service.PendingUnfollowService
import io.github.lookoutldz.bilifollower.service.job.JobService
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.ObjectMapper

@RestController
class PendingUnfollowController(
	private val pending: PendingUnfollowService,
	private val jobs: JobService,
	private val mapper: ObjectMapper,
) {

	@GetMapping(LIST)
	fun list(): List<FollowerCardResponse> = pending.list()

	@PostMapping(LIST)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun add(@Valid @RequestBody request: MidsRequest) = pending.add(request.mids)

	@DeleteMapping(LIST)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun remove(@Valid @RequestBody request: MidsRequest) = pending.remove(request.mids)

	/** Queues an UNFOLLOW job; the job fixes its targets from the list at creation time. */
	@PostMapping(EXECUTE)
	fun execute(@Valid @RequestBody request: ExecuteUnfollowRequest): JobResponse =
		jobs.create(JobType.UNFOLLOW, request.pace, mapper.writeValueAsString(mapOf("mids" to request.mids)))

	private companion object {
		const val LIST = "/api/pending-unfollows"

		// A literal ':' suffix cannot be appended to a class-level mapping (Spring joins the parts with '/').
		const val EXECUTE = "$LIST:execute"
	}
}
