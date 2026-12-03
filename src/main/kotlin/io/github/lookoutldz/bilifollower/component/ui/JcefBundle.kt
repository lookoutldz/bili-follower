package io.github.lookoutldz.bilifollower.component.ui

import java.nio.file.Files
import java.nio.file.Path

/**
 * The Chromium (JCEF) files a native package ships for the app window. The app never downloads them: without a
 * complete bundle there is no window, and the page opens in the browser.
 */
object JcefBundle {

	/** Whether [dir] holds a finished install, judged by the same two files jcefmaven checks. */
	fun isComplete(dir: Path?): Boolean =
		dir != null && Files.isRegularFile(dir.resolve("build_meta.json")) && Files.isRegularFile(dir.resolve("install.lock"))
}
