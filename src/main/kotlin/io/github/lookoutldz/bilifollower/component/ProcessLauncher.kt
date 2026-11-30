package io.github.lookoutldz.bilifollower.component

/** Starts an external process; replaceable in tests. */
fun interface ProcessLauncher {
	fun start(cmd: List<String>): Process
}
