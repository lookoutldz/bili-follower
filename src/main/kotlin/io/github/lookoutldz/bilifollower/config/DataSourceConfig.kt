package io.github.lookoutldz.bilifollower.config

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.DependsOn
import javax.sql.DataSource

@Configuration
@EnableConfigurationProperties(AppProperties::class)
class DataSourceConfig {

	/** Opens the database only once this copy holds the data directory's [io.github.lookoutldz.bilifollower.component.InstanceLock]. */
	@Bean
	@DependsOn("instanceLock")
	fun dataSource(properties: AppProperties): DataSource {
		val dbFile = DataDirInitializer.initialize(properties.dataDir)
		val config = HikariConfig().apply {
			jdbcUrl = "jdbc:sqlite:$dbFile"
			driverClassName = "org.sqlite.JDBC"
			maximumPoolSize = 1
			// sqlite-jdbc applies these as PRAGMAs on every new connection.
			addDataSourceProperty("journal_mode", "WAL")
			addDataSourceProperty("foreign_keys", "true")
		}
		return HikariDataSource(config)
	}
}
