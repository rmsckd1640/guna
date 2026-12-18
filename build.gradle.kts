plugins {
	java
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
	id("com.diffplug.spotless") version "8.12.0"
}

group = "com.guna"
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
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("com.anthropic:anthropic-java:3.24.0")
	implementation("org.flywaydb:flyway-database-postgresql")
	developmentOnly("org.springframework.boot:spring-boot-docker-compose")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-jdbc-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// local에서만 API 키 없이 뜰 수 있다 (설계서 9). 운영은 jar를 바로 실행하므로 local이 아니다.
// bootRun과 bootTestRun은 프로필을 직접 고르지 않았을 때만 local을 고른다.
tasks.withType<org.springframework.boot.gradle.tasks.run.BootRun> {
	if (System.getenv("SPRING_PROFILES_ACTIVE") == null) {
		systemProperty("spring.profiles.active", "local")
	}
}

tasks.withType<Test> {
	useJUnitPlatform()
	systemProperty("spring.profiles.active", "local")
	// 테스트의 앱은 셸에 키가 있어도 진짜 AI를 만들지 않는다.
	systemProperty("guna.ai.api-key", "")
	// 테스트는 모두 같은 IP에서 보내므로 요청 횟수 제한을 크게 푼다. 제한 테스트는 따로 낮춘다.
	systemProperty("guna.rate-limit.requests", "100000")
	// 테스트는 시계를 고정해 모든 호출 기록이 "오늘"이므로 하루 상한도 크게 푼다. 상한 테스트는 따로 낮춘다.
	systemProperty("guna.generation.daily-cap", "100000")
}

spotless {
	java {
		googleJavaFormat("2.0.0")
		removeUnusedImports()
	}
}
