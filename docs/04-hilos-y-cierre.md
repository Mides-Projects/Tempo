# 04 · Hilos y cierre

## Qué corre dónde

| Llamada | Hilo |
|---|---|
| `async`, `delay`, `repeat`, lo que se lanza en `scope` | el pool `Tempo-<name>-<n>` (cached: crece con la carga, los hilos ociosos mueren al minuto) |
| `io` | `Dispatchers.IO` |
| `sync { }`, `withContext(global)` | el hilo global de la plataforma (inline si ya estás ahí) |
| `sync(owner) { }` | el hilo dueño de `owner` (Folia); el global en las demás |
| `report` | el hilo donde falló la tarea (normalmente del pool) |

Reglas prácticas para un plugin de Bukkit:

- Nada que bloquee (red, disco, `runBlocking`) en el hilo principal ni dentro de `sync { }`.
- Nada que toque el mundo, jugadores o inventarios fuera de `sync { }` (o de `sync(player) { }`, que es
  lo correcto también en Folia).
- El pool es *cached*: código que bloquea mucho en `async` hace crecer hilos. Para eso está `io`.

## Thread-safety

`Scheduler` es entero thread-safe: lanzar, cancelar, consultar y cerrar desde cualquier hilo, a la vez.
Cada tarea se registra antes de arrancar y se borra al terminar (`invokeOnCompletion`), así que no
quedan entradas huérfanas aunque una tarea termine en microsegundos.

## Cerrar

```kotlin
override fun close()
```

- Cancela todas las tareas, el `scope` y apaga el pool (`shutdown`, no `shutdownNow`: una tarea que está
  bloqueada en algo no cancelable termina sola).
- Idempotente y seguro desde cualquier hilo, también desde una tarea del propio pool.
- Después de `close()`, todo lo que se lance nace cancelado y no corre, sin excepción: un `disable()`
  tardío no revienta al plugin que se está apagando.
- No cierra su `threading`: un `FallbackThreading` lo cierra quien lo creó.
- `sync { }` sigue funcionando después de `close()` (no usa el pool), pero en Bukkit con el plugin
  deshabilitado tira `IllegalPluginAccessException`.

## Quién cierra qué

Quien crea un scheduler lo cierra. Harbor cierra el del plugin; un registry de Loom sólo cierra un
scheduler que armó él, nunca uno que le pasaron. `Application.tempo()` se cierra solo al parar la app.

## Tareas que sobreviven al disable

Ninguna que pase por el scheduler, si se cierra. Lo que **sí** sobrevive: corrutinas lanzadas en otro
scope, tareas agendadas directo en el `BukkitScheduler` (Bukkit las cancela al deshabilitar el plugin)
y hilos propios.
