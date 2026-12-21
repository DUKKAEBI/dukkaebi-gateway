plugins {
    java
    id("org.springframework.boot")
    id("io.spring.dependency-management")
    id("com.diffplug.spotless")
}

group = "com.ducami"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
    val githubActor = providers.environmentVariable("GITHUB_ACTOR")
    val githubToken = providers.environmentVariable("GITHUB_TOKEN")
    if (githubActor.isPresent && githubToken.isPresent) {
        maven {
            url = uri("https://maven.pkg.github.com/dukkaebi/dukkaebi-common")
            credentials {
                username = githubActor.get()
                password = githubToken.get()
            }
            content {
                includeModule("com.ducami", "common-core")
                includeModule("com.ducami", "common-web")
                includeModule("com.ducami", "common-security")
            }
        }
    }
}

val commonVersion: String by project
val springCloudVersion: String by project
val archunitVersion: String by project

dependencyManagement {
    imports {
        mavenBom("org.springframework.cloud:spring-cloud-dependencies:$springCloudVersion")
    }
}

dependencies {
    implementation("com.ducami:common-core:$commonVersion")

    // --- gateway: Spring Cloud Gateway (WebFlux) + security + actuator ---
    implementation("org.springframework.cloud:spring-cloud-starter-gateway-server-webflux")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-actuator")

    // --- test ---
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("com.tngtech.archunit:archunit-junit5:$archunitVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")
}

tasks.withType<Test> {
    useJUnitPlatform()
    systemProperty("user.timezone", "UTC")
}

spotless {
    java {
        target("src/**/*.java")
        googleJavaFormat()
        removeUnusedImports()
        endWithNewline()
    }
}
