package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.component.ApplicationShutdown
import io.github.lookoutldz.bilifollower.component.ui.UiManager
import io.github.lookoutldz.bilifollower.dto.AppInfoResponse
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
class AppController(private val shutdown: ApplicationShutdown, private val ui: UiManager) {

	private val log = LoggerFactory.getLogger(javaClass)

	/** Quits the app; it stops shortly after answering. */
	@PostMapping("/app:quit")
	@ResponseStatus(HttpStatus.ACCEPTED)
	fun quit() = shutdown.request()

	/** Which UI hosts the page, so the frontend can adapt (for example, window-only controls). */
	@GetMapping("/app")
	fun info() = AppInfoResponse(ui.kind)

	/** Brings the UI to the front; sent by a second launch of the app. */
	@PostMapping("/app:show")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun show() {
		log.info("Show requested by another launch")
		ui.show()
	}
}
