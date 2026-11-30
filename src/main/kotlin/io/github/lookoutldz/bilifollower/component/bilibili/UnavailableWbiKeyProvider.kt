package io.github.lookoutldz.bilifollower.component.bilibili

import org.springframework.stereotype.Component

/** Placeholder until a later plan fetches the img/sub keys from nav. */
@Component
class UnavailableWbiKeyProvider : WbiKeyProvider {
	override fun mixinKey(): String = throw IllegalStateException("WBI keys not available")
}
