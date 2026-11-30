package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.component.events.EventHub
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter

@RestController
@RequestMapping("/api")
class EventController(private val hub: EventHub) {

	/** Server-sent events: the current gate and unfinished jobs first, then every change. */
	@GetMapping("/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
	fun events(): SseEmitter = hub.subscribe()
}
