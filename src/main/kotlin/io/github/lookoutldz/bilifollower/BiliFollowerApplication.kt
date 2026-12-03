package io.github.lookoutldz.bilifollower

import io.github.lookoutldz.bilifollower.exception.AnotherInstanceRunningException
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class BiliFollowerApplication

fun main(args: Array<String>) {
	try {
		runApplication<BiliFollowerApplication>(*args)
	} catch (e: Exception) {
		// A second launch has already opened the running copy's page and logged why it stopped; end quietly.
		if (generateSequence<Throwable>(e) { it.cause }.none { it is AnotherInstanceRunningException }) throw e
	}
}
