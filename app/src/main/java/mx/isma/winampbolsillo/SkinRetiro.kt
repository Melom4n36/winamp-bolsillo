package mx.isma.winampbolsillo

import java.util.Locale

/**
 * Skins retiradas de la colección (Diablo II y Doom). Lógica pura (sin Android), para poder probarla en la JVM.
 *
 * Se identifican por el NOMBRE EXACTO del archivo .wsz. Esa es la identidad "con certeza": un archivo que el usuario
 * haya renombrado (p. ej. "mi_favorito.wsz" que en realidad sea Doom) NO se puede determinar por el nombre y por
 * tanto NO se bloquea. Nada de esto borra archivos del teléfono: solo deja de ofrecer y de aplicar esas skins.
 */
object SkinRetiro {
    /** Nombres de archivo retirados, en minúsculas. */
    val RETIRADAS = setOf("diablo_ii.wsz", "doom_ii_amp_update.wsz")

    /** ¿El nombre de archivo corresponde, con certeza, a una skin retirada? */
    fun retirada(nombre: String): Boolean = nombre.lowercase(Locale.ROOT) in RETIRADAS

    /** ¿Debe aparecer en el selector? (es .wsz y no está retirada). */
    fun visibleEnSelector(nombre: String): Boolean = nombre.endsWith(".wsz", true) && !retirada(nombre)

    /** ¿Se puede aplicar directamente tras importarla? Una retirada identificada NO se aplica sola. */
    fun aplicableTrasImportar(nombre: String): Boolean = !retirada(nombre)
}
