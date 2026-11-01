# 02 · Scheduler

```kotlin
class Scheduler(
    val name: String,
    val threading: Threading = Threading.Inline,
    report: (String, Throwable?) -> Unit = { message, cause ->
        TempoDebug.logger.log(Level.SEVERE, "[$name] $message", cause)
    },
) : AutoCloseable
```

Uno por plugin. Harbor lo arma con el nombre y el logger del plugin y lo cierra en el shutdown; los
frameworks que corren adentro (Loom, Facet) reciben ese mismo. `report` es a dónde van las fallas: el
logger del plugin cuando lo arma Harbor; por defecto el logger JUL `"Tempo"` en `SEVERE` (antes
`System.err` con `printStackTrace`).

## Miembros

| Firma | Qué hace |
|---|---|
| `val scope: CoroutineScope` | pool propio + `SupervisorJob` + handler que manda las fallas a `report`. Para frameworks que piden un scope. Lo cancela `close()`. |
| `val global: CoroutineDispatcher` | el hilo de juego global como dispatcher: `withContext(scheduler.global) { }`. Inline si ya estás ahí. |
| `val isClosed: Boolean` | si ya corrió `close()`. |
| `fun async(block: suspend TaskContext.() -> Unit): Long` | tarea en el pool, con `sync`/`delay` a mano. Devuelve el id. |
| `fun io(block: suspend () -> Unit): Long` | tarea en `Dispatchers.IO`, para lo que bloquea red o disco. |
| `fun delay(duration: Duration, block: suspend () -> Unit): Long` | una vez, después de `duration`. |
| `fun delayTicks(ticks: Long, block: suspend () -> Unit): Long` | lo mismo en ticks (50 ms). |
| `fun repeat(interval: Duration, initialDelay: Duration = ZERO, times: Int = Int.MAX_VALUE, block: suspend (iteration: Int) -> Unit): Long` | repetida; ver abajo. |
| `fun repeatTicks(intervalTicks: Long, initialDelayTicks: Long = 0, times: Int = Int.MAX_VALUE, block: suspend (Int) -> Unit): Long` | lo mismo en ticks. |
| `fun cancel(taskId: Long): Boolean` | cancela; `false` si no existía o ya terminó. |
| `fun cancelAll()` | cancela todas las tareas (el scheduler sigue usable). |
| `fun isRunning(taskId: Long): Boolean` / `fun runningTaskCount(): Int` | consultas. |
| `suspend fun <T> sync(block: () -> T): T` | corre `block` en el hilo global y devuelve el resultado; inline si ya estás ahí. Si el que espera se cancela, el bloque no corre. |
| `suspend fun <T> sync(owner: Any, block: () -> T): T` | en el hilo dueño de `owner` (un jugador, una location); fuera de Folia es `sync`. Tira `OwnerRetiredException` si la entidad ya no existe. |
| `override fun close()` | cancela todo, el scope y el pool. Idempotente, desde cualquier hilo. |

`TaskContext` (lo que tiene a mano un `async`): `sync(block)`, `sync(owner, block)`,
`delay(duration)`. `Int.ticks` / `Long.ticks` convierten ticks a `Duration` (`20.ticks == 1.seconds`).

## Ejemplos

```kotlin
scheduler.async {
    val profile = backend.load(uuid)                        // en el pool
    sync(player) { player.sendMessage(profile.greeting) }   // en el hilo dueño del jugador
}

val board = scheduler.repeatTicks(20) { iteration -> scoreboard.refresh() }
scheduler.cancel(board)

withContext(scheduler.global) { world.spawnEntity(location, EntityType.ZOMBIE) }
```

## `repeat`: ritmo fijo, sin ráfagas, y sobrevive a sus errores

- **Ritmo fijo.** La corrida `n` toca en `inicio + n × interval`, medido con `System.nanoTime()`. El
  tiempo que tarda el bloque ya no corre todas las siguientes (antes era *fixed-delay*: una tarea de
  1 s que tardaba 200 ms corría cada 1,2 s).
- **Sin ráfagas.** Si una corrida tarda más de un período, se saltean los slots perdidos en lugar de
  dispararlos seguidos (debug `repeat` dice cuántos).
- **Una excepción no la mata.** Se reporta y el período siguiente corre igual: la primera falla en el
  acto, después como mucho un reporte por minuto con cuántas hubo entre medio. Para frenarla, `cancel`.
  Una `CancellationException` que tira el bloque mientras la tarea sigue activa (un `withTimeout` sin
  atrapar) cuenta como falla, no como parada.
- Un `interval` no positivo se toma como 1 ms en lugar de quemar un núcleo.
- Los ticks de `repeatTicks` son **de reloj** (50 ms), no ticks reales del server: con el server a
  15 TPS, `repeatTicks(20)` sigue corriendo cada segundo. Para algo atado al tick real, el
  `BukkitScheduler`.
- El bloque corre en el pool, no en el hilo principal: para tocar el mundo, `sync { }` adentro.

## Tareas de una vez

`async`, `io` y `delay` reportan su falla y terminan. Una tarea lanzada después de `close()` nace
cancelada y nunca corre, sin excepción.
