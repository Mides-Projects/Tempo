import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm") version "2.3.0" apply false
}

allprojects {
    group = "com.midesprojects.tempo"
    // Date-based versioning (YYYY.MM.DD.patch), the same scheme and the same batch as Loom, Facet,
    // Binder and Harbor: everything a product composes must be requestable under one number.
    version = "2026.11.01.1"

    repositories {
        mavenLocal()
        mavenCentral()
        maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/") { name = "spigot" }
        maven("https://repo.papermc.io/repository/maven-public/") { name = "papermc" }
        maven {
            name = "MidesProjects"
            url = uri("https://artifacts.midesprojects.com/releases")
            credentials {
                username = findProperty("mides.user") as String? ?: "user"
                password = findProperty("mides.token") as String? ?: "token"
            }
        }
    }
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "maven-publish")

    extensions.configure<KotlinJvmProjectExtension> {
        jvmToolchain(21)
    }

    // JVM 8 by default: harbor-api (JVM 8) depends on :api and harbor-bukkit on :platform:bukkit-legacy,
    // and a 1.8.8 server runs both as they are. A platform whose own API resolves only for a newer
    // JVM (Folia, Velocity, Ktor) overrides this at task level in its build script.
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_1_8)
            javaParameters.set(true)
            freeCompilerArgs.add("-Xjvm-default=all")
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.release.set(8)
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    val sourcesJar = tasks.register<Jar>("sourcesJar") {
        archiveClassifier.set("sources")
        from(project.extensions.getByType<org.gradle.api.tasks.SourceSetContainer>()["main"].allSource)
    }

    extensions.configure<PublishingExtension> {
        repositories {
            maven {
                name = "MidesProjects"
                url = uri(
                    "https://artifacts.midesprojects.com/${
                        when {
                            project.version.toString().endsWith("SNAPSHOT") -> "snapshots"
                            project.version.toString().endsWith("PRIVATE") -> "private"
                            else -> "releases"
                        }
                    }"
                )
                credentials {
                    username = findProperty("mides.user") as String? ?: "user"
                    password = findProperty("mides.token") as String? ?: "token"
                }
            }
        }
        publications {
            create<MavenPublication>("mavenJava") {
                from(components["java"])
                artifact(sourcesJar)
                // :api -> api, :platform:folia -> platform-folia (same scheme as Binder).
                artifactId = project.path.removePrefix(":").replace(':', '-')
            }
        }
    }
}
