plugins {
    kotlin("jvm")
}

// The contract and the scheduler, without a single platform class: all it knows is kotlinx.coroutines.
// Loom, Facet, Harbor and Jarvis depend on this; the platform modules next door give it a real Threading.
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")

    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
