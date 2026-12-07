# 06 · Build y publicación

- Gradle (wrapper del repo), Kotlin 2.3.0, toolchain JDK 21. Bytecode JVM 8 por defecto (`api`,
  `bukkit-legacy`, `fallback`, porque llegan a un 1.8.8), JVM 17 para `velocity` y `ktor`, JVM 21 para
  `folia` y JVM 25 con toolchain 25 para `minestom`; los cuatro lo pisan a nivel de tarea en su `build.gradle.kts`.
- `group = com.midesprojects.tempo`, `artifactId` del path (`:platform:folia` → `platform-folia`).
- Versión con fecha `YYYY.MM.DD.<n>` en `build.gradle.kts`, la misma tanda que Loom, Facet, Binder y
  Harbor.
- `./gradlew build` compila y corre los tests (`api`, `fallback`, `ktor`). `./gradlew publish` sube al
  Reposilite de Mides (`releases`/`snapshots`/`private` por sufijo) con `mides.user` / `mides.token` en
  `~/.gradle/gradle.properties`.
- Dependencias de plataforma `compileOnly`: spigot-api 1.8.8, folia-api 1.20.6, velocity-api 3.4.0,
  ktor-server-core 3.4.2, minestom 2026.12.07a-26.3. El server las provee.
