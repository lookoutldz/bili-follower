package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.FollowerCardResponse
import io.github.lookoutldz.bilifollower.dto.MidsRequest
import io.github.lookoutldz.bilifollower.service.PendingUnfollowService
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/pending-unfollows")
class PendingUnfollowController(private val pending: PendingUnfollowService) {

	@GetMapping
	fun list(): List<FollowerCardResponse> = pending.list()

	@PostMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun add(@Valid @RequestBody request: MidsRequest) = pending.add(request.mids)

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun remove(@Valid @RequestBody request: MidsRequest) = pending.remove(request.mids)
}
