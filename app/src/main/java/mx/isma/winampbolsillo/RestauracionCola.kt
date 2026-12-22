package mx.isma.winampbolsillo

/**
 * Regla de restauración de la cola en curso (lógica pura, probable en JVM). ADD-03.
 *
 * La cola tiene UNA sola fuente de verdad: el servicio de reproducción, que la guarda (QueueStore) y la restaura al
 * crearse. La pantalla NO escribe la cola (MainActivity.saveQueue es no-op) y solo la restaura como respaldo cuando el
 * reproductor está vacío y no hay una cola entrante pendiente. Así servicio y pantalla nunca restauran a la vez sobre
 * un estado vivo, no se sobrescribe la posición/canción más reciente, y no se duplican elementos (la restauración usa
 * setMediaItems, que reemplaza). Esta función solo hace explícito ese guardado; no cambia el comportamiento existente.
 */
object RestauracionCola {
    fun pantallaDebeRestaurar(hayColaPendiente: Boolean, itemsEnReproductor: Int): Boolean =
        !hayColaPendiente && itemsEnReproductor == 0
}
