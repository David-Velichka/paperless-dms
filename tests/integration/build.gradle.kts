plugins {
	java
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.paperless"
version = "1.0.0"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(25)
	}
}

repositories {
	mavenCentral()
}

dependencyManagement {
	imports {
		mavenBom("org.springframework.boot:spring-boot-dependencies:4.2.1")
	}
}

dependencies {
	testImplementation("org.junit.jupiter:junit-jupiter")
	testImplementation("org.assertj:assertj-core")
	testImplementation("org.awaitility:awaitility")
	testImplementation("org.springframework:spring-web")
	testImplementation("tools.jackson.core:jackson-databind")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
	useJUnitPlatform()
	// The test talks to a running stack, so it must run every time
	outputs.upToDateWhen { false }
	systemProperty("paperless.baseUrl", findProperty("paperless.baseUrl") ?: "http://localhost")
	testLogging {
		events("passed", "failed", "skipped")
		exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
	}
}
