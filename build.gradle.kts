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
