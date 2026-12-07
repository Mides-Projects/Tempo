# 01 · Arquitectura

| Módulo (artifact) | Paquete | Qué es | JVM | Lo usan |
|---|---|---|---|---|
| `:api` (`api`) | `com.midesprojects.tempo` | `Threading`, `Scheduler`, `TaskContext`, `ticks`, `TempoDebug` | 8 | Loom, Facet, Harbor, Jarvis |
| `:platform:bukkit-legacy` (`platform-bukkit-legacy`) | `…tempo.platform.bukkit` | `BukkitThreading` (1.8.8 en adelante) y `detect()` | 8 | Harbor, Loom, Facet |
| `:platform:folia` (`platform-folia`) | `…tempo.platform.folia` | `FoliaThreading`: global / región / entidad / async | 21 | Loom folia y modern |
| `:platform:velocity` (`platform-velocity`) | `…tempo.platform.velocity` | `VelocityThreading` | 17 | Harbor, Loom velocity |
| `:platform:minestom` (`platform-minestom`) | `…tempo.platform.minestom` | `MinestomThreading`: próximo tick / hilo virtual | 25 | Loom minestom (pendiente) |
| `:platform:ktor` (`platform-ktor`) | `…tempo.platform.ktor` | `KtorThreading`, `Application.tempo()` | 17 | Edge |
| `:platform:fallback` (`platform-fallback`) | `…tempo.platform.fallback` | `FallbackThreading`: un hilo de juego propio y un pool | 8 | herramientas, tests |

`api` sólo conoce kotlinx-coroutines. Cada plataforma implementa `Threading` (cinco miembros) y nada
más: `Scheduler` es el mismo en todos lados.

```
 Scheduler(name, threading, report)
   ├── pool propio  "Tempo-<name>-<n>"  (async, delay, repeat, scope)
   ├── Dispatchers.IO                   (io)
   └── threading                        (sync, sync(owner), global)
          ├── BukkitThreading   → BukkitScheduler (main thread)
          ├── FoliaThreading    → GlobalRegion / Region / Entity / Async schedulers
          ├── VelocityThreading → proxy scheduler
          ├── KtorThreading     → scope de la Application
          └── FallbackThreading → hilo "<name>-game" + pool
```

## Versiones de server y de cliente

Tempo no manda paquetes ni toca cosas que dependan de la versión del cliente: un jugador 1.7 (ViaRewind),
1.8 o 1.20+ en el mismo server es indistinto para el scheduler. Lo que sí importa es la versión del
**server** (ver [03](03-plataformas.md)): `api` y `bukkit-legacy` compilan a JVM 8 y sólo usan llamadas
de Bukkit que existen desde 1.8.8, así que el mismo jar corre en Natural (Spigot 1.8.8) y en Paper
1.20/1.21; Folia necesita `platform-folia` en el jar.
