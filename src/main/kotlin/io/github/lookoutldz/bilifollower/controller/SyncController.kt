package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.SyncResultResponse
import io.github.lookoutldz.bilifollower.dto.SyncStatusResponse
import io.github.lookoutldz.bilifollower.service.SyncService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/sync")
class SyncController(private val sync: SyncService) {

	@PostMapping("/followings")
	fun syncFollowings(): SyncResultResponse = sync.syncFollowings()

	@GetMapping("/status")
	fun status(): SyncStatusResponse = sync.status()
}
