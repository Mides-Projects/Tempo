# 07 · Changelog

## 2026.12.07.1

- **`platform-minestom`** nuevo: `MinestomThreading` para servidores Minestom 26.x (`global` en el
  próximo tick, `async` en un hilo virtual). Compila con JDK 25. Ver [03](03-plataformas.md). Nadie lo
  corrió todavía en un servidor real.
- El build aplica Tuned, harmless y el resolver de toolchains de foojay.

## 2026.11.01.1

- **`TempoDebug`** nuevo: switch de debug con categorías, `-Dtempo.debug`, logger JUL `Tempo`.
- **`report` por defecto** escribe al logger JUL `Tempo` en `SEVERE` en lugar de `System.err` +
  `printStackTrace`.
- **`repeat` / `repeatTicks`**:
  - una excepción en una vuelta ya **no mata** la tarea: se reporta (la primera y después una por minuto)
    y sigue;
  - ritmo fijo en lugar de demora fija: ya no se atrasa lo que tarda el bloque en cada período, y si se
    pasa, saltea slots en lugar de dispararlos seguidos;
  - un intervalo no positivo se toma como 1 ms en lugar de girar en vacío.
- **Hilos del pool** numerados: `Tempo-<name>-<n>`.
- **`FallbackThreading`** reconoce su hilo de juego por identidad; los hilos async se numeran.

Sin cambios de API: ninguna firma pública cambió, así que lo compilado contra `2026.09.16.1` corre
igual. Lo que cambia es el comportamiento de `repeat` ante errores (sigue en vez de parar) y su ritmo.

## 2026.09.16.1

Versión inicial con fecha: `Scheduler`, `Threading` y las cinco plataformas.
