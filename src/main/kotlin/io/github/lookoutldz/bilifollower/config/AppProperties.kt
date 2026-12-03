package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.component.ui.UiMode
import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

@ConfigurationProperties(prefix = "bili-follower")
data class AppProperties(
	val dataDir: Path = defaultDataDir(),
	/** How the page is shown: `auto` picks the app window when the package bundles one, else the browser. */
	val ui: UiMode = UiMode.AUTO,
	val devOrigins: List<String> = emptyList(),
	/**
	 * The Chromium (JCEF) files for the app window. Native packages set it with
	 * `-Dbili-follower.jcef-dir=$APPDIR/jcef`; when unset there is no window.
	 */
	val jcefDir: Path? = null,
)

/** `~/.bili-follower`, used when `bili-follower.data-dir` is not set. */
fun defaultDataDir(): Path = Path.of(System.getProperty("user.home"), ".bili-follower")
