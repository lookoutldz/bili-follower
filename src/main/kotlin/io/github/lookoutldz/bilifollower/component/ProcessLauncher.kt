package io.github.lookoutldz.bilifollower.component

/** Starts an external process; replaceable in tests. */
fun interface ProcessLauncher {
	fun start(cmd: List<String>): Process

	companion object {
		/** Runs the command with its output discarded. */
		val SYSTEM = ProcessLauncher { cmd ->
			ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
		}
	}
}
