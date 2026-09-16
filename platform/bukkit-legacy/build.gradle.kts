plugins {
    kotlin("jvm")
}

// Classic Bukkit: one main thread and the BukkitScheduler. Fits every Bukkit/Spigot/Paper server that is
// NOT Folia; BukkitThreading.detect() picks :platform:folia when it is.
dependencies {
    api(project(":api"))

    // 1.8.8: the oldest server Tempo runs on; only calls that have existed since then are used.
    compileOnly("org.spigotmc:spigot-api:1.8.8-R0.1-SNAPSHOT") {
        exclude(group = "net.md-5", module = "bungeecord-chat")
    }
}
