package io.github.lookoutldz.bilifollower.support

import org.springframework.beans.factory.config.BeanFactoryPostProcessor
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import java.nio.file.Path

/**
 * 测试专用守卫：任何 Spring 测试上下文在创建 Bean（打开数据库）之前，
 * 若解析出的数据目录是真实的 ~/.bili-follower 则立即失败。
 *
 * 通过 META-INF/spring.factories 注册为 ApplicationContextInitializer；
 * 检查放在 BeanFactoryPostProcessor 中，以确保 @DynamicPropertySource 等属性源已就绪。
 */
class RealDataDirGuard : ApplicationContextInitializer<ConfigurableApplicationContext> {
	override fun initialize(context: ConfigurableApplicationContext) {
		context.addBeanFactoryPostProcessor(BeanFactoryPostProcessor {
			val configured = context.environment.getProperty("bili-follower.data-dir")
			val realDir = Path.of(System.getProperty("user.home"), ".bili-follower").toAbsolutePath().normalize()
			val resolved = configured?.let { Path.of(it).toAbsolutePath().normalize() } ?: realDir
			check(resolved != realDir) {
				"测试禁止使用真实数据目录 $realDir：请通过 @DynamicPropertySource 覆盖 bili-follower.data-dir，或使用 src/test/resources 中的临时目录默认值"
			}
		})
	}
}
