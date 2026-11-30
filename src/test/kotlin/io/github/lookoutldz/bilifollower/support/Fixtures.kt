package io.github.lookoutldz.bilifollower.support

object Fixtures {
	fun load(name: String): String =
		checkNotNull(Fixtures::class.java.getResourceAsStream("/bilibili/$name")) { "Missing fixture $name" }
			.use { it.readBytes().toString(Charsets.UTF_8) }
}
