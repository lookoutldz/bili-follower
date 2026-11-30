import com.github.gradle.node.pnpm.task.PnpmTask

plugins {
	alias(libs.plugins.kotlin.jvm)
	alias(libs.plugins.kotlin.spring)
	alias(libs.plugins.kotlin.jpa)
	alias(libs.plugins.spring.boot)
	alias(libs.plugins.spring.dependency.management)
	alias(libs.plugins.node.gradle)
}

group = "io.github.lookoutldz"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation(libs.spring.boot.starter.data.jpa)
	implementation(libs.spring.boot.starter.flyway)
	implementation(libs.spring.boot.starter.validation)
	implementation(libs.spring.boot.starter.webmvc)
	implementation(libs.kotlin.reflect)
	implementation(libs.jackson.module.kotlin)
	implementation(libs.sqlite.jdbc)
	implementation(libs.hibernate.community.dialects)
	testImplementation(libs.spring.boot.starter.data.jpa.test)
	testImplementation(libs.spring.boot.starter.flyway.test)
	testImplementation(libs.spring.boot.starter.validation.test)
	testImplementation(libs.spring.boot.starter.webmvc.test)
	testImplementation(libs.kotlin.test.junit5)
	testRuntimeOnly(libs.junit.platform.launcher)
}

kotlin {
	compilerOptions {
		freeCompilerArgs.addAll("-Xjsr305=strict", "-Xemit-jvm-type-annotations")
	}
}

tasks.withType<Test> {
	useJUnitPlatform()
	jvmArgs("--enable-native-access=ALL-UNNAMED")
}

// Frontend: built with the locally installed pnpm; -PskipFrontend skips it (e.g. backend tests).
val skipFrontend = providers.gradleProperty("skipFrontend").isPresent

node {
	download = false
	nodeProjectDir = layout.projectDirectory.dir("frontend")
}

val frontendInstall = tasks.register<PnpmTask>("frontendInstall") {
	description = "Installs frontend dependencies from the lockfile."
	inputs.files("frontend/package.json", "frontend/pnpm-lock.yaml")
	outputs.dir("frontend/node_modules")
	args = listOf("install", "--frozen-lockfile")
	onlyIf { !skipFrontend }
}

val pnpmBuild = tasks.register<PnpmTask>("pnpmBuild") {
	group = "build"
	description = "Builds the frontend into frontend/dist."
	dependsOn(frontendInstall)
	inputs.dir("frontend/src")
	inputs.files(
		"frontend/package.json",
		"frontend/pnpm-lock.yaml",
		"frontend/index.html",
		"frontend/vite.config.ts",
		"frontend/tsconfig.json",
		"frontend/tsconfig.app.json",
		"frontend/tsconfig.node.json",
		"frontend/components.json",
	).optional()
	outputs.dir("frontend/dist")
	args = listOf("run", "build")
	onlyIf { !skipFrontend }
}

tasks.processResources {
	if (!skipFrontend) {
		dependsOn(pnpmBuild)
		from(layout.projectDirectory.dir("frontend/dist")) {
			into("static")
		}
	}
}

tasks.bootJar {
	archiveFileName = "bili-follower.jar"
}
