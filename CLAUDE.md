# Tempo — reglas del repo

> **Antes de hacer nada, leé el handbook de Mides**: `../Handbook-master/` en la carpeta local, o
> https://github.com/Mides-Projects/handbook. Ahí están las reglas generales (sincronizar, ramas,
> commits, roadmap, publicación). Este archivo dice solo lo propio de este repo.

Scheduler de un plugin: un pool, un supervisor y una vuelta al hilo del juego.

Documentos del repo: [`README.md`](README.md).

## Roadmap

El roadmap de este repo está en `roadmap/`: `README.md` (índice), `01-features.md` (qué) y
`02-fases.md` (cuándo). Los ADRs están en `03-decisiones.md` y los defectos conocidos y pedidos a
otros repos en `04-hallazgos.md`.

## Excepciones

- `platform:minestom` compila con **JDK 25** y no con 21: Minestom para 26.x lo exige (ADR-001).
