package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.exception.AnotherInstanceRunningException
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer
import org.springframework.boot.diagnostics.FailureAnalysis

/** Logs a short explanation instead of a stack trace when another copy of the app already runs. */
class AnotherInstanceFailureAnalyzer : AbstractFailureAnalyzer<AnotherInstanceRunningException>() {

	override fun analyze(rootFailure: Throwable, cause: AnotherInstanceRunningException): FailureAnalysis =
		FailureAnalysis(
			"Another bili-follower instance is already using ${cause.dataDir}" +
				(cause.url?.let { "; its page is $it" } ?: "."),
			"The running instance was asked to bring itself to the front. Use it, or quit it first (设置 → 退出程序). To run a separate copy, start it with " +
				"another --bili-follower.data-dir and --server.port.",
			cause,
		)
}
