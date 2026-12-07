# 03 · Decisiones

## ADR-001 · `platform-minestom` compila con JDK 25

**Fecha:** 2026-12-07 · **Estado:** aceptado

**Contexto.** Minestom para 26.x está compilado para Java 25, como el juego. El resto de Tempo usa
toolchain 21 y bytecode 8, 17 o 21 según el módulo.

**Decisión.** Solo `platform:minestom` usa toolchain y bytecode 25. Para que una máquina sin JDK 25 no
rompa el build, `settings.gradle.kts` aplica `org.gradle.toolchains.foojay-resolver-convention`, que le
deja a Gradle bajarse el JDK que falte. Es la misma decisión que Loom tomó para su `platform:minestom`
(su ADR-002). Queda como excepción en el `CLAUDE.md`.

## ADR-002 · En Minestom, `global` es el próximo tick y `owned` es `global`

**Fecha:** 2026-12-07 · **Estado:** aceptado

**Contexto.** Minestom no tiene un hilo principal único: un hilo agenda el tick y uno o más hilos de
tick procesan los chunks y sus entidades. Por defecto hay un solo hilo de tick.

**Decisión.** `isGlobal` vale en cualquier hilo de tick de Minestom (`TickThread` o
`TickSchedulerThread`). `global` corre ahí mismo si ya está en uno y si no agenda la tarea para el
próximo tick del servidor. `owned` es `global`: no se promete nada más fino que un tick. `async` va a un
hilo virtual, porque es para trabajo que bloquea y el servidor ya corre en Java 25.

**Consecuencias.** En un servidor con varios hilos de tick, un `owned(jugador)` puede correr en un hilo
que no es el dueño de ese jugador. El contrato de Minestom para eso es `Acquirable`; queda como M-02.
