package mx.isma.winampbolsillo

import android.content.Context
import android.net.Uri

/**
 * Diagnóstico de permisos de lectura de música (Storage Access Framework).
 * Android guarda los permisos persistentes por app (máximo 512 desde Android 11). Si se llega al tope,
 * los permisos nuevos fallan en silencio y solo duran hasta que se cierra la app (o se actualiza).
 */
object Permisos {
    const val MAX = 512

    class Reporte(val total: Int, val carpetas: Int, val sueltos: Int, val canciones: Int, val sinAcceso: Int, val listasAfectadas: List<String>)

    /** Una canción tiene acceso si su permiso exacto está guardado o si pertenece a una carpeta guardada. */
    fun revisar(context: Context): Reporte {
        val granted = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }
        val trees = granted.filter { it.pathSegments.firstOrNull() == "tree" }
        val treeKeys = trees.map { it.authority + "/" + it.pathSegments.getOrNull(1) }.toSet()
        val exact = granted.map { it.toString() }.toSet()
        val musica = MusicLibrary.hasPermission(context)
        var canciones = 0
        val conPermiso = guardado(exact, treeKeys, musica)
        var sin = 0
        val afectadas = ArrayList<String>()
        // null = la lista en curso, que no se alcanza por nombre.
        val listas: List<String?> = PlaylistStore.names(context) + null
        for (n in listas) {
            val l = (if (n == null) PlaylistStore.loadCola(context) else PlaylistStore.load(context, n)) ?: continue
            var malas = 0
            for (u in l.uris) {
                canciones++
                if (!conPermiso(u)) malas++
            }
            sin += malas
            if (malas > 0) afectadas.add(n ?: "lista en curso")
        }
        return Reporte(granted.size, trees.size, granted.size - trees.size, canciones, sin, afectadas)
    }

    /** Las de la Biblioteca (content://media) dependen del permiso "Música y audio", no de SAF. */
    private fun guardado(exactos: Set<String>, carpetas: Set<String>, musica: Boolean): (String) -> Boolean = { u ->
        val uri = Uri.parse(u)
        (uri.authority == "media" && musica) || u in exactos || (uri.pathSegments.firstOrNull() == "tree" &&
            (uri.authority + "/" + uri.pathSegments.getOrNull(1)) in carpetas)
    }

    /**
     * Abre una por una las canciones distintas de las listas (KOS-14). Solo a petición de la persona, nunca al arrancar ni
     * al reproducir. No cambia nada ni suelta permisos. Llamar fuera del hilo de la pantalla.
     */
    fun comprobarArchivos(context: Context): String {
        val granted = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }
        val carpetas = granted.filter { it.pathSegments.firstOrNull() == "tree" }.map { it.authority + "/" + it.pathSegments.getOrNull(1) }.toSet()
        val conPermiso = guardado(granted.map { it.toString() }.toSet(), carpetas, MusicLibrary.hasPermission(context))
        val vistas = HashMap<String, Acceso>()
        val afectadas = ArrayList<String>()
        for (n in PlaylistStore.names(context) + listOf<String?>(null)) {
            val l = (if (n == null) PlaylistStore.loadCola(context) else PlaylistStore.load(context, n)) ?: continue
            val pistas = Reconocimiento.alinear(l.uris, l.pistas)
            var mala = false
            for ((i, u) in l.uris.withIndex()) {
                val a = vistas.getOrPut(u) {
                    if (ReferenciaM3u.es(u)) Acceso.SIN_LOCALIZAR
                    else {
                        val apertura = abrir(context, u)
                        val contradice = apertura == Apertura.ABRE && runCatching { Backup.identidadContradice(context, pistas[i], u) }.getOrDefault(false)
                        DiagnosticoAcceso.clasificar(conPermiso(u), apertura, contradice)
                    }
                }
                if (a != Acceso.DISPONIBLE) mala = true
            }
            if (mala) afectadas.add(n ?: "lista en curso")
        }
        return DiagnosticoAcceso.texto(vistas.values.groupingBy { it }.eachCount(), afectadas)
    }

    private fun abrir(context: Context, u: String): Apertura = try {
        if (context.contentResolver.openFileDescriptor(Uri.parse(u), "r")?.use { true } == true) Apertura.ABRE else Apertura.FALLO
    } catch (_: SecurityException) { Apertura.DENEGADO
    } catch (_: java.io.FileNotFoundException) { Apertura.NO_EXISTE
    } catch (_: Exception) { Apertura.FALLO }

    /** Suelta los permisos de archivos sueltos que ya no aparecen en ninguna lista. Hoy desactivado: ver [LiberacionPermisos]. */
    fun liberarSobrantes(context: Context): Int = if (!LiberacionPermisos.AUTOMATICA) 0 else LiberacionPermisos.soltar(
        java.io.File(context.filesDir, "playlists").apply { mkdirs() }, context.filesDir,
        persistidas = {
            context.contentResolver.persistedUriPermissions.map { it.uri }
                .filter { it.pathSegments.firstOrNull() != "tree" }.map { it.toString() }
        },
        soltarUna = { u ->
            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(u), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        },
    )

    fun texto(r: Reporte): String = buildString {
        when {
            r.canciones == 0 -> append("Todo en orden. Cuando agregues canciones o carpetas, aquí verás si Kosmofonic puede leerlas.")
            r.sinAcceso == 0 -> append("Todo en orden: Kosmofonic puede leer las ${r.canciones} canciones de tus listas.")
            else -> {
                append("${r.sinAcceso} de ${r.canciones} canciones de tus listas no tienen un permiso guardado. Usa \"Reconectar música de mis listas\".")
                if (r.listasAfectadas.isNotEmpty()) append("\nListas afectadas: " + r.listasAfectadas.take(6).joinToString(", "))
            }
        }
        if (r.total >= MAX - 10) append("\n⚠ Android ya no deja guardar más accesos a archivos sueltos: mejor agrega carpetas o usa Mi música.")
    }
}
