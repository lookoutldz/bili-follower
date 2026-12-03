import com.github.gradle.node.pnpm.task.PnpmTask
import java.io.ByteArrayOutputStream

plugins {
	alias(libs.plugins.kotlin.jvm)
	alias(libs.plugins.kotlin.spring)
	alias(libs.plugins.kotlin.jpa)
	alias(libs.plugins.spring.boot)
	alias(libs.plugins.spring.dependency.management)
	alias(libs.plugins.node.gradle)
}

group = "io.github.lookoutldz"
version = "1.1.0"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

val osName = System.getProperty("os.name").lowercase()
val isMac = osName.contains("mac")
val isWindows = osName.contains("windows")
val platform = when {
	isMac -> "macos"
	isWindows -> "windows"
	else -> "linux"
}
val arch = when (val a = System.getProperty("os.arch").lowercase()) {
	"aarch64", "arm64" -> "arm64"
	"amd64", "x86_64" -> "x64"
	else -> a
}

// OpenJFX for the app window: compile-only, so the boot jar, bootRun and tests run without it. Native packages link
// the current platform's jars into their runtime (see jlinkRuntime).
val javafxClassifier = when {
	isMac && arch == "arm64" -> "mac-aarch64"
	isMac -> "mac"
	isWindows -> "win"
	arch == "arm64" -> "linux-aarch64"
	else -> "linux"
}
val javafx = configurations.create("javafx") { isTransitive = false }
configurations.compileOnly { extendsFrom(javafx) }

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
	listOf(
		libs.javafx.base, libs.javafx.graphics, libs.javafx.controls, libs.javafx.media, libs.javafx.web,
		libs.jdk.jsobject,
	).forEach { javafx(variantOf(it) { classifier(javafxClassifier) }) }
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

// ---- Native packages ----
// Links a trimmed Java runtime from the toolchain JDK, then wraps it with the boot jar into an app image and an
// installer for the current OS (jpackage cannot build for other systems). The JDK must be exactly
// `packagingJdkVersion`, so every package bundles the same runtime. Packages carry the project version unless
// -PappVersion=1.2.3 overrides it.

/** A task that runs tools from the toolchain JDK's `bin` directory. */
abstract class JdkToolTask : DefaultTask() {
	@get:Inject abstract val exec: ExecOperations
	@get:Inject abstract val fs: FileSystemOperations

	@get:Nested abstract val javaLauncher: Property<JavaLauncher>

	protected fun jdkTool(name: String): File {
		val windows = System.getProperty("os.name").lowercase().contains("windows")
		val bin = javaLauncher.get().metadata.installationPath.dir("bin")
		return bin.file(if (windows) "$name.exe" else name).asFile
	}
}

abstract class JlinkRuntime : JdkToolTask() {
	@get:Input abstract val expectedJdkVersion: Property<String>
	@get:Classpath abstract val libraries: ConfigurableFileCollection
	@get:Classpath abstract val classes: ConfigurableFileCollection
	@get:Input abstract val extraModules: ListProperty<String>
	/** Modular jars to link besides the JDK's own modules. */
	@get:Classpath abstract val modulePath: ConfigurableFileCollection
	/** Modules the linked runtime must contain; checked against its `release` file. */
	@get:Input abstract val requiredModules: ListProperty<String>
	@get:OutputDirectory abstract val outputDirectory: DirectoryProperty

	@TaskAction
	fun link() {
		val jdk = javaLauncher.get().metadata
		val actual = jdk.javaRuntimeVersion.substringBefore('-')
		check(actual == expectedJdkVersion.get()) {
			"Packaging needs JDK ${expectedJdkVersion.get()} (packagingJdkVersion), but the toolchain is $actual at " +
				"${jdk.installationPath}"
		}
		val deps = ByteArrayOutputStream()
		exec.exec {
			executable(jdkTool("jdeps"))
			args("--ignore-missing-deps", "--multi-release", jdk.languageVersion.asInt(), "--print-module-deps")
			args("--class-path", libraries.asPath)
			args(classes.files.filter { it.exists() })
			standardOutput = deps
		}
		val modules = (deps.toString().trim().split(',') + extraModules.get()).filter { it.isNotBlank() }.toSortedSet()
		logger.lifecycle("Linking runtime with modules: {}", modules.joinToString(","))
		fs.delete { delete(outputDirectory) }
		exec.exec {
			executable(jdkTool("jlink"))
			if (!modulePath.isEmpty) args("--module-path", modulePath.asPath)
			args("--add-modules", modules.joinToString(","), "--include-locales=en,zh")
			args("--strip-debug", "--no-man-pages", "--no-header-files")
			args("--output", outputDirectory.get().asFile)
		}
		val release = outputDirectory.file("release").get().asFile
		val linked = release.readLines().firstOrNull { it.startsWith("MODULES=") }
			?.substringAfter('=')?.trim('"')?.split(' ')?.toSet().orEmpty()
		val missing = requiredModules.get().filterNot { it in linked }
		check(missing.isEmpty()) { "The linked runtime lacks modules $missing (see $release)" }
	}
}

abstract class JPackage : JdkToolTask() {
	@get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
	@get:Input abstract val appVersion: Property<String>
	@get:Input abstract val arguments: ListProperty<String>
	@get:OutputDirectory abstract val destination: DirectoryProperty

	@TaskAction
	fun pack() {
		val version = appVersion.get()
		// macOS wants 1–3 numbers with a non-zero first one; MSI caps the first at 255.
		check(Regex("""[1-9]\d{0,2}(\.\d+){0,2}""").matches(version)) {
			"App version '$version' must be 1 to 3 dot-separated numbers starting with 1–255, e.g. 1.0.0 (-PappVersion)"
		}
		fs.delete { delete(destination) }
		exec.exec {
			executable(jdkTool("jpackage"))
			args(arguments.get())
			args("--app-version", version, "--dest", destination.get().asFile)
		}
	}
}

val appName = "BiliFollower"
val packageVersion = providers.gradleProperty("appVersion").orElse(version.toString())
val packagingLauncher = javaToolchains.launcherFor(java.toolchain)
val jpackageDir = layout.buildDirectory.dir("jpackage")
// Made by packaging/icons/generate.sh. The installer needs it too: it does not take the main
// launcher's icon from the app image (Linux shortcut, macOS dmg volume icon).
val appIcon = layout.projectDirectory.file(
	"packaging/icons/$appName." + when {
		isMac -> "icns"
		isWindows -> "ico"
		else -> "png"
	},
)

val jlinkRuntime = tasks.register<JlinkRuntime>("jlinkRuntime") {
	group = "distribution"
	description = "Links a trimmed Java runtime with the modules the app needs."
	javaLauncher = packagingLauncher
	expectedJdkVersion = providers.gradleProperty("packagingJdkVersion")
	libraries.from(configurations.runtimeClasspath)
	classes.from(sourceSets.main.map { it.output.classesDirs })
	// Not found by jdeps but needed at runtime: extra charsets, Chinese locale data, and the app window.
	extraModules = listOf("jdk.charsets", "jdk.localedata", "jdk.zipfs", "javafx.web")
	modulePath.from(javafx)
	requiredModules = listOf("javafx.web", "javafx.controls")
	outputDirectory = jpackageDir.map { it.dir("runtime") }
}

val jpackageInput = tasks.register<Sync>("jpackageInput") {
	from(tasks.bootJar)
	into(jpackageDir.map { it.dir("input") })
}

val jpackageImage = tasks.register<JPackage>("jpackageImage") {
	group = "distribution"
	description = "Builds the app image (folder with launcher and runtime) for the current OS."
	javaLauncher = packagingLauncher
	sources.from(jpackageInput, jlinkRuntime, appIcon)
	appVersion = packageVersion
	destination = jpackageDir.map { it.dir("image") }
	arguments.addAll(
		"--type", "app-image",
		"--name", appName,
		"--icon", appIcon.asFile.path,
		"--vendor", "lookoutldz",
		"--description", "Organize your Bilibili followings locally",
		"--input", jpackageDir.get().dir("input").asFile.path,
		"--main-jar", "bili-follower.jar",
		"--runtime-image", jpackageDir.get().dir("runtime").asFile.path,
		"--java-options", "--enable-native-access=ALL-UNNAMED,javafx.graphics,javafx.media,javafx.web",
	)
	if (isMac) arguments.addAll("--mac-package-identifier", "io.github.lookoutldz.bilifollower")
}

val imageDir = jpackageDir.map { it.dir("image/" + if (isMac) "$appName.app" else appName) }

val jpackageInstaller = tasks.register<JPackage>("jpackageInstaller") {
	group = "distribution"
	description = "Builds the installer for the current OS: dmg (macOS), msi (Windows) or deb (Linux)."
	javaLauncher = packagingLauncher
	sources.from(jpackageImage, appIcon)
	appVersion = packageVersion
	destination = jpackageDir.map { it.dir("installer") }
	arguments.addAll("--name", appName, "--app-image", imageDir.get().asFile.path, "--icon", appIcon.asFile.path)
	when {
		isMac -> arguments.addAll("--type", "dmg")
		isWindows -> arguments.addAll(
			"--type", "msi",
			"--win-per-user-install", "--win-menu", "--win-shortcut",
			// Fixed for every release, so a new msi replaces the installed version.
			"--win-upgrade-uuid", "6c0b1f4e-3d1a-4c55-9a8e-5a1d8f0b6e21",
		)
		else -> arguments.addAll(
			"--type", "deb",
			"--linux-package-name", "bili-follower",
			"--linux-shortcut", "--linux-app-category", "net",
			// What the JavaFX WebView window needs from the system.
			"--linux-package-deps", "libgtk-3-0, libxtst6, libxxf86vm1, libgl1, libxslt1.1",
		)
	}
}

val distDir = layout.buildDirectory.dir("dist")
val distBaseName = packageVersion.map { "$appName-$it-$platform-$arch" }

val portableArchive = if (isWindows) {
	tasks.register<Zip>("portableArchive") {
		from(jpackageImage.map { it.destination })
		archiveFileName = distBaseName.map { "$it.zip" }
		destinationDirectory = distDir
	}
} else {
	tasks.register<Tar>("portableArchive") {
		from(jpackageImage.map { it.destination })
		compression = Compression.GZIP
		archiveFileName = distBaseName.map { "$it.tar.gz" }
		destinationDirectory = distDir
	}
}

tasks.register<Copy>("packageDist") {
	group = "distribution"
	description = "Collects the installer and (except on macOS) a portable archive into build/dist."
	from(jpackageInstaller.map { it.destination }) {
		rename { file -> distBaseName.get() + "." + file.substringAfterLast('.') }
	}
	if (!isMac) dependsOn(portableArchive)
	into(distDir)
}
