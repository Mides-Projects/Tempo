plugins {
    kotlin("jvm")
}

// A Ktor server application: no game thread, just the application's own coroutine scope. compileOnly:
// the application brings its Ktor.
dependencies {
    api(project(":api"))

    compileOnly("io.ktor:ktor-server-core:3.4.2")

    testImplementation(kotlin("test"))
    testImplementation("io.ktor:ktor-server-core:3.4.2")
    testImplementation("io.ktor:ktor-server-test-host:3.4.2")
}

// Ktor 3 servers run on modern JDKs; the JVM 8 of the rest of Tempo is for what reaches a 1.8.8.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}
tasks.withType<JavaCompile>().configureEach { options.release.set(17) }
