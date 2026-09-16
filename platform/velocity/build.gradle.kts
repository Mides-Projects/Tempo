plugins {
    kotlin("jvm")
}

dependencies {
    api(project(":api"))

    // compileOnly: the proxy provides it.
    compileOnly("com.velocitypowered:velocity-api:3.4.0")
}

// Velocity 3.4 requires Java 17; the JVM 8 of the rest of Tempo is for what reaches a 1.8.8. Task level,
// like the root's 1.8: task configuration overrides the extension's.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}
tasks.withType<JavaCompile>().configureEach { options.release.set(17) }
