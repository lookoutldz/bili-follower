package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.FollowerCardResponse
import io.github.lookoutldz.bilifollower.dto.FollowerQuery
import io.github.lookoutldz.bilifollower.dto.PageResponse
import io.github.lookoutldz.bilifollower.service.FollowerQueryService
import io.github.lookoutldz.bilifollower.service.UploadsService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/followers")
class FollowerController(private val followers: FollowerQueryService, private val uploads: UploadsService) {

	@GetMapping
	fun list(@ModelAttribute query: FollowerQuery): PageResponse<FollowerCardResponse> = followers.query(query)

	@GetMapping("/{mid}")
	fun get(@PathVariable mid: Long): FollowerCardResponse = followers.get(mid)

	/** Foreground refresh of one person's recent uploads; goes through the gate like any request. */
	@PostMapping("/{mid}/uploads:refresh")
	fun refreshUploads(@PathVariable mid: Long): FollowerCardResponse = uploads.refresh(mid)
}
