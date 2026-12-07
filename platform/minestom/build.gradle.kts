plugins {
    kotlin("jvm")
}

dependencies {
    api(project(":api"))

    // The server is a Minestom application and brings Minestom itself.
    compileOnly("net.minestom:minestom:2026.12.07a-26.3")

    testImplementation(kotlin("test"))
    testImplementation("net.minestom:minestom:2026.12.07a-26.3")
    testImplementation("net.minestom:testing:2026.12.07a-26.3")
}

// Minestom for 26.x is compiled for Java 25, as the game is: the only module off the JDK 21 toolchain
// (roadmap ADR-001).
kotlin {
    jvmToolchain(25)
}
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25)
}
tasks.withType<JavaCompile>().configureEach { options.release.set(25) }

tasks.test {
    // Minestom only lets its testing library create a server when it is told it runs inside a test.
    systemProperty("minestom.inside-test", "true")
}
