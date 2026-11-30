package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.service.SettingsService
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/settings")
class SettingsController(private val settings: SettingsService) {

	@GetMapping
	fun get(): AppSettings = settings.get()

	@PutMapping
	fun update(@RequestBody request: AppSettings): AppSettings = settings.update(request)
}
