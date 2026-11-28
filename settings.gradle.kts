pluginManagement {
    val springBootVersion: String by settings
    val dependencyManagementVersion: String by settings
    val spotlessVersion: String by settings
    plugins {
        id("org.springframework.boot") version springBootVersion
        id("io.spring.dependency-management") version dependencyManagementVersion
        id("com.diffplug.spotless") version spotlessVersion
    }
}

rootProject.name = "dukkaebi-gateway"
