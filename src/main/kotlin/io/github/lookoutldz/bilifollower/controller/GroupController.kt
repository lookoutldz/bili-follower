package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.GroupMembersResult
import io.github.lookoutldz.bilifollower.dto.GroupNameRequest
import io.github.lookoutldz.bilifollower.dto.GroupResponse
import io.github.lookoutldz.bilifollower.dto.MidsRequest
import io.github.lookoutldz.bilifollower.service.GroupService
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/groups")
class GroupController(private val groups: GroupService) {

	@GetMapping
	fun list(): List<GroupResponse> = groups.list()

	@PostMapping
	fun create(@RequestBody request: GroupNameRequest): GroupResponse = groups.create(request.name)

	@PatchMapping("/{tagId}")
	fun rename(@PathVariable tagId: Long, @RequestBody request: GroupNameRequest): GroupResponse =
		groups.rename(tagId, request.name)

	@DeleteMapping("/{tagId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun delete(@PathVariable tagId: Long) = groups.delete(tagId)

	@PostMapping("/{tagId}/members:move")
	fun move(@PathVariable tagId: Long, @Valid @RequestBody request: MidsRequest): GroupMembersResult =
		groups.move(tagId, request.mids)

	@PostMapping("/{tagId}/members:add")
	fun add(@PathVariable tagId: Long, @Valid @RequestBody request: MidsRequest): GroupMembersResult =
		groups.add(tagId, request.mids)

	@PostMapping("/{tagId}/members:remove")
	fun remove(@PathVariable tagId: Long, @Valid @RequestBody request: MidsRequest): GroupMembersResult =
		groups.remove(tagId, request.mids)
}
