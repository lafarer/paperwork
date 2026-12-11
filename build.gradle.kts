plugins {
	java
	alias(libs.plugins.spring.boot.plugin)
}

group = "be.lafargue"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(libs.versions.java.get())
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation(platform(libs.spring.boot.bom))

	developmentOnly(platform(libs.spring.boot.bom))
	developmentOnly(libs.spring.boot.devtools)
	implementation(libs.spring.boot.starter.thymeleaf)
	implementation(libs.spring.boot.starter.webmvc)
	implementation(libs.spring.boot.starter.validation)
	implementation(libs.spring.boot.starter.jackson)
	implementation(libs.pdfbox)
	implementation(libs.pdfjs.dist)
	compileOnly(libs.lombok)
	implementation(libs.htmx.spring.boot.thymeleaf)
	implementation(libs.shadleaf.spring.boot.starter)
	implementation(libs.webjars.locator.lite)
	implementation(libs.webjars.htmx)
	implementation(libs.jackson.dataformat.yaml)
	annotationProcessor(platform(libs.spring.boot.bom))
	annotationProcessor(libs.lombok)

	testCompileOnly(platform(libs.spring.boot.bom))
	testImplementation(libs.spring.boot.starter.thymeleaf.test)
	testImplementation(libs.spring.boot.starter.webmvc.test)
	testImplementation(libs.archunit.junit5)
	//testRuntimeOnly("org.junit.platform:junit-platform-launcher")
	testAnnotationProcessor(platform(libs.spring.boot.bom))
	testAnnotationProcessor(libs.lombok)
}

tasks.withType<Test> {
	useJUnitPlatform()
}

tasks.bootRun {
	// IDE autocomplete metadata for Shadleaf's sl: tags - only meaningful while actively coding
	// with the dev loop running. Writes relative to the working directory, which is only
	// guaranteed writable here (a Gradle-launched dev run) - NOT in the packaged app, where
	// Finder/double-click launches start with cwd=/ (read-only), crashing context startup.
	systemProperty("shadleaf.dev.web-types-file", "shadleaf.web-types.json")
}

tasks.register<Exec>("jpackage") {
	dependsOn(tasks.named("bootJar"))

	val bootJar = tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar").get()
	val jarFile = bootJar.archiveFile.get().asFile
	val outputDir = layout.buildDirectory.dir("jpackage").get().asFile
	// Staging dir with only the target JAR - avoids bundling leftover JARs from previous builds
	val inputDir = layout.buildDirectory.dir("jpackage-input").get().asFile
	val os = org.gradle.internal.os.OperatingSystem.current()

	doFirst {
		outputDir.deleteRecursively()
		outputDir.mkdirs()
		inputDir.deleteRecursively()
		inputDir.mkdirs()
		jarFile.copyTo(File(inputDir, jarFile.name), overwrite = true)
	}

	commandLine(buildList {
		val javaHome = System.getenv("JAVA_HOME") ?: System.getProperty("java.home")
		add("$javaHome/bin/jpackage")
		add("--type"); add(when {
			os.isMacOsX -> "dmg"
			os.isWindows -> "msi"
			else -> "deb"
		})
		add("--name"); add("Paperwork")
		// jpackage requires a major version >= 1 on macOS; the project's own 0.0.x-SNAPSHOT
		// versioning (pre-1.0, still under active development) doesn't qualify, so the installer
		// gets its own independent version number rather than the Gradle project version.
		add("--app-version"); add("1.0.0")
		add("--input"); add(inputDir.absolutePath)
		add("--main-jar"); add(jarFile.name)
		add("--dest"); add(outputDir.absolutePath)
		add("--vendor"); add("Eric Lafargue")
		add("--java-options"); add("-Xmx512m")
		val iconExt = if (os.isMacOsX) "icns" else "ico"
		val iconFile = file("packaging/paperwork.$iconExt")
		if (iconFile.exists()) {
			add("--icon"); add(iconFile.absolutePath)
		}
		if (os.isMacOsX) {
			add("--mac-package-identifier"); add("be.lafargue.paperwork")
			// The system tray icon (ApplicationStartup/TrayIconSupport) is the one interaction
			// surface on both platforms now - "Open"/"Quit" live there, so the Dock icon would
			// just be redundant clutter for an app with no window of its own.
			add("--java-options"); add("-Dapple.awt.UIElement=true")
		}
		if (os.isWindows) {
			add("--win-dir-chooser")
			add("--win-menu")
			add("--win-menu-group"); add("Paperwork")
			add("--win-shortcut-prompt")
		}
	})
}
