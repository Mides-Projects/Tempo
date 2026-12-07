# 01 · Features

## Plataformas

| Id | Qué | Prioridad | Estado |
|---|---|---|---|
| M-01 | Minestom: `MinestomThreading` (`platform-minestom`): `global` en el próximo tick, `async` fuera de los hilos de tick | alta | 🧪 |
| M-02 | Minestom: `owned(entidad)` por el `Acquirable` de la entidad, para servidores con más de un hilo de tick | baja | ⬜ |

Quién lo pidió: Loom (su hallazgo H-01, que hoy trae un `Threading` de Minestom interino) y el plan de
la red para 26.3, donde Harbor, Facet y Jarvis van a necesitar un scheduler en Minestom.
