---
tipo: feature
---
Tempo tiene `platform-minestom`: el scheduler de siempre corriendo sobre los ticks de un servidor Minestom 26.3.
Qué probar: en un servidor Minestom, un `scheduler.sync { }` lanzado desde otro hilo tiene que correr en el tick siguiente, y un `async { }` fuera de los hilos de tick.
