package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration
@EnableConfigurationProperties(GateProperties::class)
class GateConfig {

	@Bean
	fun bilibiliGate(props: GateProperties): BilibiliGate =
		BilibiliGate(Clock.systemUTC(), { Thread.sleep(it) }, props)
}
