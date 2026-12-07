# 03 · Plataformas (`Threading`)

```kotlin
interface Threading {
    val isGlobal: Boolean
    fun owns(owner: Any): Boolean = isGlobal
    fun global(block: Runnable)
    fun owned(owner: Any, block: Runnable, retired: Runnable = Runnable {})
    fun async(block: Runnable)

    companion object { val Inline: Threading }
}
class OwnerRetiredException(val owner: Any) : IllegalStateException
```

- `global`: el hilo de juego (main thread en Bukkit, global tick thread en Folia, una tarea del runtime
  en proxy/Ktor). Inline si ya estás ahí.
- `owned`: el hilo dueño de algo. Existe por Folia; en las demás es `global`. De `block` y `retired`
  corre exactamente uno.
- `async`: fuera del hilo de juego.
- Toda implementación se puede llamar desde cualquier hilo.
- `Threading.Inline` corre todo en el hilo que llama: tests y código sin plataforma.

## Spigot 1.8.8 (Natural) y Paper 1.20/1.21 sin regiones — `BukkitThreading`

```kotlin
class BukkitThreading(plugin: Plugin) : Threading
fun BukkitThreading.Companion.detect(plugin: Plugin): Threading
```

Un solo hilo principal dueño de todo: `isGlobal` es `Bukkit.isPrimaryThread()`, `global` es inline o
`runTask`, `owned` es `global` sin mirar el dueño, `async` es `runTaskAsynchronously`. Sólo usa llamadas
que existen desde 1.8.8, así que el mismo jar (JVM 8) corre en Natural y en Paper moderno.

Con el plugin deshabilitado, `runTask` tira `IllegalPluginAccessException`: un `sync { }` después del
`onDisable` falla con eso, que es la señal correcta de que algo sigue agendando tarde.

`detect(plugin)` devuelve `FoliaThreading` si el server es Folia (por la clase
`io.papermc.paper.threadedregions.RegionizedServer`) y `BukkitThreading` si no. En Folia,
`platform-folia` tiene que estar en el jar del plugin; si no está, falla en el arranque con un mensaje
claro en lugar de un `UnsupportedOperationException` del `BukkitScheduler` más tarde. En Paper 1.20+
**sin** Folia elige `BukkitThreading`, que es correcto ahí.

## Folia (y Paper 1.20+) — `FoliaThreading`

```kotlin
class FoliaThreading(plugin: Plugin) : Threading
```

- Una `Entity` va por su `EntityScheduler`, que además avisa `retired` si la entidad se fue antes de
  correr (y si ya no estaba al agendar, `run` devuelve `null` y se corre `retired` acá).
- Una `Location` o un `Block` van por el `RegionScheduler` de su región.
- Cualquier otra cosa, al global.
- `owns` pregunta a Folia si el hilo actual es dueño, así que un salto a la región en la que ya estás es
  inline.

Compila contra folia-api 1.20.6 (JVM 21). En un Paper sin regiones también funciona: los schedulers de
región existen y corren todos en el main thread.

## Velocity — `VelocityThreading`

```kotlin
class VelocityThreading(plugin: Any, server: ProxyServer) : Threading
```

El proxy no tiene hilo de juego: `isGlobal` siempre es `false` y los tres saltos son una tarea del
scheduler del proxy a nombre del plugin. Lo que compra un `sync { }` acá es salir del hilo que llama (un
evento) sin bloquearlo. `plugin` es el objeto que Velocity conoce como plugin (en Harbor, `instance`).

## Minestom — `MinestomThreading`

```kotlin
class MinestomThreading(ticks: Scheduler = MinecraftServer.getSchedulerManager()) : Threading, AutoCloseable
```

Minestom no tiene un hilo principal único: un hilo agenda el tick y uno o más hilos de tick procesan
chunks y entidades. `isGlobal` vale en cualquiera de ellos. `global` corre ahí mismo o, desde otro hilo,
en el próximo tick; `owned` es `global`; `async` va a un hilo virtual. `close()` apaga ese pool. Con
varios hilos de tick, `owned(jugador)` no garantiza el hilo dueño del jugador (roadmap M-02).

Compila contra Minestom 2026.12.07a-26.3 (JVM 25). Pasa sus tests sobre la librería de pruebas de
Minestom; nadie lo corrió todavía en un servidor real.

## Ktor — `KtorThreading` y `Application.tempo()`

```kotlin
class KtorThreading(scope: CoroutineScope, dispatcher: CoroutineDispatcher = Dispatchers.Default) : Threading
fun Application.tempo(name: String = javaClass.simpleName.ifEmpty { "ktor" }): Scheduler
```

Sin hilo de juego: `global`/`owned` lanzan en el scope de la aplicación sobre `dispatcher`, `async` en
`Dispatchers.IO`. `tempo()` arma un `Scheduler` por `Application` (el mismo en llamadas concurrentes),
reportando al log de la aplicación y cerrado en `ApplicationStopping`.

Ojo: después de que la aplicación para, lo que se lanza se descarta en silencio. Un `sync { }` llamado
desde **fuera** de un scope que se cancela con la app quedaría esperando para siempre; desde el
scheduler mismo no pasa, porque `close()` cancela al que espera.

## Sin plataforma — `FallbackThreading`

```kotlin
class FallbackThreading(name: String = "tempo") : Threading, AutoCloseable {
    val isClosed: Boolean
    fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean
}
```

Un hilo dedicado `<name>-game` hace de hilo de juego (todo lo de `global` corre ahí, de a uno, en
orden) y un pool `<name>-async-<n>` toma lo async. El hilo de juego se reconoce por identidad (antes por
nombre, y el modo debug de kotlinx, que le agrega ` @coroutine#N`, lo hacía dejar de reconocerse).
Es dueño de sus hilos: lo cierra quien lo creó, no el `Scheduler`. Lo que se manda después de `close()`
se descarta.
