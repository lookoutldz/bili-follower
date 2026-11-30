package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.CreateJobRequest
import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.service.job.JobService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.ObjectMapper

@RestController
@RequestMapping("/api/jobs")
class JobController(private val jobs: JobService, private val mapper: ObjectMapper) {

	@GetMapping
	fun list(): List<JobResponse> = jobs.list()

	@PostMapping
	fun create(@RequestBody request: CreateJobRequest): JobResponse =
		jobs.create(request.type, request.pace, mapper.writeValueAsString(request.params))

	@PostMapping("/{id}:pause")
	fun pause(@PathVariable id: Long): JobResponse = jobs.pause(id)

	@PostMapping("/{id}:resume")
	fun resume(@PathVariable id: Long): JobResponse = jobs.resume(id)

	@PostMapping("/{id}:cancel")
	fun cancel(@PathVariable id: Long): JobResponse = jobs.cancel(id)
}
