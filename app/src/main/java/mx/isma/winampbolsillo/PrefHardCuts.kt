package mx.isma.winampbolsillo

/**
 * Preferencia "Cortes al ritmo" (hardCuts): cambia de visual de golpe con los bajos, como el MilkDrop original.
 *
 * El valor por defecto (cuando NO hay preferencia guardada) es **true**. Centralizado aquí para que Ajustes, la
 * pantalla principal y el visualizador usen exactamente el mismo valor en el primer arranque y tras recrearse.
 * Lógica pura (sin Android) para poder probar en la JVM los tres casos: sin preferencia, guardado true, guardado false.
 */
object PrefHardCuts {
    const val CLAVE = "hardCuts"
    const val DEFECTO = true

    /**
     * Valor efectivo de hardCuts. Modela exactamente `prefs.getBoolean(CLAVE, DEFECTO)`:
     * si la preferencia está guardada se respeta su valor (incluido un false explícito); si no, se usa [DEFECTO].
     */
    fun efectivo(guardada: Boolean, valor: Boolean): Boolean = if (guardada) valor else DEFECTO
}
