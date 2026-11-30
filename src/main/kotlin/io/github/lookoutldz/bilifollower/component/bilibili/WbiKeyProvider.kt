package io.github.lookoutldz.bilifollower.component.bilibili

fun interface WbiKeyProvider {
	/** The current WBI mixin key (see [WbiSigner.mixinKey]). */
	fun mixinKey(): String

	/** Drops any cached key so the next [mixinKey] fetches a fresh one. */
	fun invalidate() {}
}
