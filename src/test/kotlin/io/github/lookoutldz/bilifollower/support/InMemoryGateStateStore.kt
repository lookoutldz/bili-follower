package io.github.lookoutldz.bilifollower.support

import io.github.lookoutldz.bilifollower.component.bilibili.GateSnapshot
import io.github.lookoutldz.bilifollower.component.bilibili.GateStateStore

/** [GateStateStore] that keeps the last saved snapshot in memory; [saves] counts writes. */
class InMemoryGateStateStore(var saved: GateSnapshot? = null) : GateStateStore {
	var saves = 0
		private set

	override fun load(): GateSnapshot? = saved

	override fun save(snapshot: GateSnapshot) {
		saved = snapshot
		saves++
	}
}
