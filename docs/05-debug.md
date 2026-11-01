# 05 · Debug

```kotlin
object TempoDebug {
    const val TASK = "task"; const val REPEAT = "repeat"; const val REPORT = "report"

    val logger: java.util.logging.Logger          // Logger.getLogger("Tempo")
    @Volatile var enabled: Boolean
    fun enable(vararg names: String)
    fun disable(vararg names: String)             // sin argumentos: todas
    fun enabledCategories(): Set<String>
    fun isEnabled(category: String): Boolean
    inline fun debug(category: String, message: () -> String)
    inline fun debug(category: String, cause: Throwable?, message: () -> String)
    fun warnEvery(key: String, category: String, message: String,
                  cause: Throwable? = null, intervalMillis: Long = 60_000)
}
```

## Cómo prenderlo

- Al arrancar: `-Dtempo.debug=true` o `-Dtempo.debug=task,repeat`.
- Por código: `TempoDebug.enabled = true` o `TempoDebug.enable("repeat")`.
- Desde el juego: Jarvis conecta `/jarvis debug tempo` a este switch.

Apagado cuesta una lectura volátil por llamada.

| Categoría | Qué loguea |
|---|---|
| `task` | cancelaciones por id y el cierre del scheduler (con cuántas tareas quedaban) |
| `repeat` | cada vez que una tarea repetida se pasó de su período y salteó slots |
| `report` | **cada** falla con su stack trace, incluso las que el límite de un reporte por minuto de `repeat` calla |

## A dónde van los errores sin debug

Al `report` del scheduler: el logger del plugin si lo armó Harbor, o el logger JUL `Tempo` en `SEVERE`
por defecto (nunca `System.err`). Una tarea repetida que falla en cada vuelta reporta la primera y
después una por minuto con la cuenta.
