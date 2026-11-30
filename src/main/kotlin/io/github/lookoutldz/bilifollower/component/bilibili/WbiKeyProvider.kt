package io.github.lookoutldz.bilifollower.component.bilibili

fun interface WbiKeyProvider {
	/** The current WBI mixin key (see [WbiSigner.mixinKey]). */
	fun mixinKey(): String
}
