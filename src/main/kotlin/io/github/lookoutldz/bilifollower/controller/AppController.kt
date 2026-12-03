package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.component.ApplicationShutdown
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
class AppController(private val shutdown: ApplicationShutdown) {

	/** Quits the app; it stops shortly after answering. */
	@PostMapping("/app:quit")
	@ResponseStatus(HttpStatus.ACCEPTED)
	fun quit() = shutdown.request()
}
