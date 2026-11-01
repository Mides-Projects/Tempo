# Tempo — documentación

Tempo es el scheduler de todos los plugins y servicios de Mides: Loom, Facet, Harbor y Jarvis corren
sus corrutinas en el mismo, y lo único que cambia entre Bukkit, Folia, Velocity, un server Ktor o una
JVM pelada es cómo se llega a cada hilo (`Threading`).

| # | Página | De qué trata |
|---|---|---|
| 01 | [Arquitectura](01-arquitectura.md) | módulos, JVM de cada uno, quién usa qué |
| 02 | [Scheduler](02-scheduler.md) | toda la API de `Scheduler` y `TaskContext`, con ejemplos |
| 03 | [Plataformas](03-plataformas.md) | `Threading` y sus implementaciones: 1.8.8, Paper, Folia, Velocity, Ktor, fallback |
| 04 | [Hilos y cierre](04-hilos-y-cierre.md) | reglas de hilos, `close()`, quién cierra qué, tareas que sobreviven |
| 05 | [Debug](05-debug.md) | `TempoDebug`: el switch, las categorías, a dónde van los errores |
| 06 | [Build y publicación](06-build-y-publicacion.md) | Gradle, Reposilite, versión |
| 07 | [Changelog](07-changelog.md) | qué cambió en cada versión |

Convención: estas páginas están en español; identificadores, KDoc y commits, en inglés. Las firmas
están copiadas del código de esta versión.
