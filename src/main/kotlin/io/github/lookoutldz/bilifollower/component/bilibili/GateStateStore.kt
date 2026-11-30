package io.github.lookoutldz.bilifollower.component.bilibili

/** Where [BilibiliGate] keeps its state across restarts. */
interface GateStateStore {
	/** The last saved snapshot, or null when none was saved or it cannot be read. */
	fun load(): GateSnapshot?

	fun save(snapshot: GateSnapshot)
}
