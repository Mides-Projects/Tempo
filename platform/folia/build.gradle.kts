plugins {
    kotlin("jvm")
}

// Folia, and Paper 1.20+ as well: the region schedulers (global, region, entity, async) are part of the
// Paper API and, on a Paper without regions, all run on the main thread, so this module is correct on
// both. BukkitThreading.detect() only picks it when the server IS Folia; plain Paper is fine with
// :platform:bukkit-legacy.
dependencies {
    api(project(":api"))

    // 1.20.6: the first Folia API with the full scheduler surface. compileOnly: the server provides it.
    compileOnly("dev.folia:folia-api:1.20.6-R0.1-SNAPSHOT")
}

// folia-api 1.20.6 only resolves for JVM 21: this module runs on modern servers, so it targets that; the
// JVM 8 of the rest of Tempo is for what reaches a 1.8.8. Task level, like the root's 1.8: task
// configuration overrides the extension's.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
}
tasks.withType<JavaCompile>().configureEach { options.release.set(21) }
