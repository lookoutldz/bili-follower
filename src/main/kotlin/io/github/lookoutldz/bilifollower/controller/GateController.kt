package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import io.github.lookoutldz.bilifollower.dto.GateStatusResponse
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
class GateController(private val gate: BilibiliGate) {

	@GetMapping("/gate")
	fun status(): GateStatusResponse = response()

	/** Only a STOPPED gate needs a manual resume; cooldowns end on their own. */
	@PostMapping("/gate:resume")
	fun resume(): GateStatusResponse {
		if (gate.status().mode != GateMode.STOPPED) throw BadRequestException("当前不需要恢复")
		gate.resumeManually()
		return response()
	}

	private fun response(): GateStatusResponse {
		val status = gate.status()
		val remaining = if (status.mode == GateMode.COOLDOWN) gate.cooldownRemaining() else null
		return GateStatusResponse(
			status.mode, status.cooldownUntil, remaining?.seconds?.coerceAtLeast(0), status.consecutiveHits,
		)
	}
}
