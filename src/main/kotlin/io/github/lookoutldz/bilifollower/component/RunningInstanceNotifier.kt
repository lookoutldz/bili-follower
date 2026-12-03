package io.github.lookoutldz.bilifollower.component

import io.github.lookoutldz.bilifollower.config.ClientHeader
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Asks the already running copy of the app to bring its UI to the front. Never throws. */
fun interface RunningInstanceNotifier {
	fun show(baseUrl: String)
}

@Component
class HttpRunningInstanceNotifier : RunningInstanceNotifier {

	private val log = LoggerFactory.getLogger(javaClass)

	override fun show(baseUrl: String) {
		try {
			val client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build()
			val request = HttpRequest.newBuilder(URI.create("${baseUrl}api/app:show"))
				.timeout(TIMEOUT)
				.header(ClientHeader.NAME, ClientHeader.VALUE)
				.POST(HttpRequest.BodyPublishers.noBody())
				.build()
			client.send(request, HttpResponse.BodyHandlers.discarding())
		} catch (e: Exception) {
			if (e is InterruptedException) Thread.currentThread().interrupt()
			log.warn("Could not ask the running instance at {} to show itself: {}", baseUrl, e.message)
		}
	}

	private companion object {
		val TIMEOUT: Duration = Duration.ofSeconds(5)
	}
}
