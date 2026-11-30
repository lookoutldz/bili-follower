package io.github.lookoutldz.bilifollower.config

/** The custom header the frontend sends on every request. Other sites cannot add it without an approved preflight. */
object ClientHeader {
	const val NAME = "X-Bili-Follower"
	const val VALUE = "1"
}
