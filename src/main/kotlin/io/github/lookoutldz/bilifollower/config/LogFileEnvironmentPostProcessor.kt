package io.github.lookoutldz.bilifollower.config

import org.springframework.boot.EnvironmentPostProcessor
import org.springframework.boot.SpringApplication
import org.springframework.core.Ordered
import org.springframework.core.env.ConfigurableEnvironment
import org.springframework.core.env.MapPropertySource
import java.nio.file.Path

/**
 * Points `logging.file.name` at `<data-dir>/logs/bili-follower.log` before the logging system starts (unless it is
 * set explicitly). The resolved data dir is pinned as well, so a value built from `${random.*}` (as in tests) gives
 * the same directory to logging and to [AppProperties]. Runs after the config files are loaded.
 */
class LogFileEnvironmentPostProcessor : EnvironmentPostProcessor, Ordered {

	override fun postProcessEnvironment(environment: ConfigurableEnvironment, application: SpringApplication) {
		val dataDir = environment.getProperty(DATA_DIR) ?: defaultDataDir().toString()
		val values = mutableMapOf<String, Any>(DATA_DIR to dataDir)
		if (!environment.containsProperty(LOG_FILE)) {
			values[LOG_FILE] = Path.of(dataDir, "logs", "bili-follower.log").toString()
		}
		environment.propertySources.addFirst(MapPropertySource(SOURCE_NAME, values))
	}

	override fun getOrder(): Int = Ordered.LOWEST_PRECEDENCE

	private companion object {
		const val DATA_DIR = "bili-follower.data-dir"
		const val LOG_FILE = "logging.file.name"
		const val SOURCE_NAME = "biliFollowerLogFile"
	}
}
