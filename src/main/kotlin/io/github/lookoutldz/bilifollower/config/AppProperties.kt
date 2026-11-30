package io.github.lookoutldz.bilifollower.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path

@ConfigurationProperties(prefix = "bili-follower")
data class AppProperties(
	val dataDir: Path = Path.of(System.getProperty("user.home"), ".bili-follower"),
	val openBrowser: Boolean = true,
	val devOrigins: List<String> = emptyList(),
)
