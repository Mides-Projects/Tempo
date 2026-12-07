// Tuned (libs internas al día) y harmless (changelog para testers) viven en el Reposilite de Mides,
// no en el plugin portal. Los `?: "user"/"token"` dejan configurar sin credenciales.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        listOf("releases", "snapshots").forEach { repo ->
            maven {
                name = "MidesProjects${repo.replaceFirstChar { it.uppercase() }}"
                url = uri("https://artifacts.midesprojects.com/$repo")
                credentials {
                    username = providers.gradleProperty("mides.user").orNull ?: "user"
                    password = providers.gradleProperty("mides.token").orNull ?: "token"
                }
            }
        }
    }
}

plugins {
    id("com.midesprojects.tuned") version "2026.11.01.1"
    id("com.midesprojects.harmless") version "2026.12.05.1"
    // platform:minestom compiles with JDK 25; this lets Gradle download a JDK the machine lacks (ADR-001).
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "Tempo"

include(":api")
include(":platform:bukkit-legacy")
include(":platform:folia")
include(":platform:velocity")
include(":platform:ktor")
include(":platform:fallback")
include(":platform:minestom")
