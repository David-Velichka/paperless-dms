plugins {
	java
	jacoco
	id("org.springframework.boot") version "4.2.1"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.paperless"
version = "0.5.0"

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
		mavenBom("org.springframework.ai:spring-ai-bom:2.1.1")
	}
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-rabbitmq")
	implementation("org.springframework.boot:spring-boot-starter-jackson")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.ai:spring-ai-starter-model-google-genai")
	// Retry and circuit breaker annotations need AspectJ on the classpath
	implementation("io.github.resilience4j:resilience4j-spring-boot4:2.4.0")
	implementation("org.springframework.boot:spring-boot-starter-aspectj")

	compileOnly("org.projectlombok:lombok")
	annotationProcessor("org.projectlombok:lombok")

	testImplementation("org.springframework.boot:spring-boot-starter-test")
	testCompileOnly("org.projectlombok:lombok")
	testAnnotationProcessor("org.projectlombok:lombok")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
	useJUnitPlatform()
}

// Unit tests run without Spring context, tests tagged "integration" start one
tasks.test {
	useJUnitPlatform {
		excludeTags("integration")
	}
	finalizedBy(tasks.jacocoTestReport)
}

val integrationTest by tasks.registering(Test::class) {
	description = "Runs the tests tagged integration (Spring context)."
	group = "verification"
	testClassesDirs = sourceSets.test.get().output.classesDirs
	classpath = sourceSets.test.get().runtimeClasspath
	useJUnitPlatform {
		includeTags("integration")
	}
	shouldRunAfter(tasks.test)
	finalizedBy(tasks.jacocoTestReport)
}

// Coverage report (build/reports/jacoco) and >70% line coverage check over both test tasks
tasks.jacocoTestReport {
	executionData(tasks.test.get(), integrationTest.get())
}

tasks.jacocoTestCoverageVerification {
	executionData(tasks.test.get(), integrationTest.get())
	violationRules {
		rule {
			limit {
				counter = "LINE"
				minimum = "0.70".toBigDecimal()
			}
		}
	}
}

tasks.check {
	dependsOn(integrationTest)
	dependsOn(tasks.jacocoTestCoverageVerification)
}
