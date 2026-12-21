package mx.isma.winampbolsillo

/**
 * Nombres de archivo al importar skins (lógica pura, probable en JVM). No hace E/S: solo decide nombres.
 * El flujo real (MainActivity) valida en un archivo temporal y solo entonces coloca el resultado con un nombre
 * que NO colisione, para no sobrescribir ni borrar una copia existente del usuario.
 */
object SkinImport {
    /** Nombre .wsz de destino a partir del nombre mostrado del origen (quita .wsz/.zip y asegura la extensión). */
    fun nombreArchivo(display: String): String {
        val base = if (display.endsWith(".wsz", true) || display.endsWith(".zip", true))
            display.substringBeforeLast('.') else display
        val limpio = base.ifBlank { "skin" }
        return "$limpio.wsz"
    }

    /**
     * Destino sin colisión: si [nombre] ya existe, prueba "x (2).wsz", "x (3).wsz"… Nunca devuelve un nombre que
     * ya exista, así que colocar el archivo con este nombre jamás sobrescribe ni borra una copia existente.
     */
    fun destinoSinColision(nombre: String, existe: (String) -> Boolean): String {
        if (!existe(nombre)) return nombre
        val base = nombre.removeSuffix(".wsz")
        var i = 2
        while (existe("$base ($i).wsz")) i++
        return "$base ($i).wsz"
    }

    sealed class Resultado {
        /** La skin de origen es retirada (Doom/Diablo): no se importa, no aparece, no se aplica. */
        object SaltarRetirada : Resultado()
        /** El archivo no es una skin válida (vacío, no-zip, sin main.bmp): se rechaza sin tocar nada del usuario. */
        object Rechazar : Resultado()
        /** Se importa con este nombre, garantizado sin colisión (no sobrescribe ninguna copia existente). */
        data class Importar(val nombreFinal: String) : Resultado()
    }

    /**
     * Decisión completa de importar un archivo (lógica pura, probable con bytes reales). El ORDEN importa:
     * 1) se fija la identidad por el nombre de ORIGEN y, si es retirada, se descarta ANTES de resolver colisiones
     *    (así una Diablo/Doom no reaparece por quedar renombrada "… (2)");
     * 2) se valida el contenido real con [SkinArchivo], exigiendo que el recurso principal DECODIFIQUE —el
     *    decodificador [decodifica] se inyecta: en Android es BitmapFactory, en pruebas uno que reconoce imágenes
     *    reales por su cabecera;
     * 3) solo entonces se elige un nombre sin colisión (que no sobrescribe ninguna copia existente).
     *
     * Límite conocido: la identidad de retirada es por nombre de origen. Un archivo que el usuario haya RENOMBRADO
     * antes (p. ej. una Doom guardada como "mi_skin.wsz") no se reconoce por aquí; la retirada no bloquea por contenido.
     */
    fun decidir(
        nombreMostrado: String,
        bytes: ByteArray,
        decodifica: (ByteArray) -> Boolean,
        existe: (String) -> Boolean
    ): Resultado {
        val name = nombreArchivo(nombreMostrado)
        if (SkinRetiro.retirada(name)) return Resultado.SaltarRetirada
        if (!SkinArchivo.validar(bytes, decodifica)) return Resultado.Rechazar
        return Resultado.Importar(destinoSinColision(name) { existe(it) })
    }
}
