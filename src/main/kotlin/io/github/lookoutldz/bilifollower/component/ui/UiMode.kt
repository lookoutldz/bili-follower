package io.github.lookoutldz.bilifollower.component.ui

/** The `bili-follower.ui` setting (written in lower case, e.g. `ui: browser`). */
enum class UiMode { AUTO, WINDOW, BROWSER, NONE }

/** The interface actually in use once the mode and the runtime are taken into account. */
enum class UiKind { WINDOW, BROWSER, NONE }

/** Window modes fall back to the browser when the runtime has no app window (no complete JCEF bundle). */
fun resolveUiKind(mode: UiMode, windowAvailable: Boolean): UiKind = when (mode) {
	UiMode.AUTO, UiMode.WINDOW -> if (windowAvailable) UiKind.WINDOW else UiKind.BROWSER
	UiMode.BROWSER -> UiKind.BROWSER
	UiMode.NONE -> UiKind.NONE
}
