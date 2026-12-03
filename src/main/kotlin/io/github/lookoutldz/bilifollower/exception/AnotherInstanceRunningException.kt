package io.github.lookoutldz.bilifollower.exception

import java.nio.file.Path

/** Another copy of the app holds the lock on [dataDir]; [url] is the page it serves, if it has published one yet. */
class AnotherInstanceRunningException(val dataDir: Path, val url: String?) :
	RuntimeException("Another bili-follower instance is already using $dataDir")
