package io.github.lookoutldz.bilifollower.component.ui.jcef

import java.nio.file.Path

/** [path] with `.json` added unless its name already ends with it, as native save dialogs do for a typed name. */
internal fun withJsonExtension(path: Path): Path {
	val name = path.fileName.toString()
	return if (name.endsWith(".json", ignoreCase = true)) path else path.resolveSibling("$name.json")
}
