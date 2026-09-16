plugins {
    kotlin("jvm")
}

// No platform at all: a Threading with threads of its own, so a standalone tool, a test harness or a
// plugin whose platform is not (yet) detected gets real thread separation instead of `Threading.Inline`.
dependencies {
    api(project(":api"))

    testImplementation(kotlin("test"))
}
