package mx.isma.winampbolsillo

import android.app.Activity
import android.app.AlertDialog
import android.widget.Toast

/** Diálogos pequeños del respaldo. Solo muestran texto y llaman a Backup; la lógica está en BackupCore.kt y RevisionPendientes.kt. */
object BackupUi {

    /** Qué se puede afirmar de un respaldo recién hecho: completo, con omisiones y/o sin comprobar en el destino. */
    fun resumenExportacion(r: Backup.Result): String {
        val sb = StringBuilder("${r.prefs} ajustes y ${r.files} archivos.\n")
        sb.append(if (r.verificado) "Comprobado: lo guardado coincide con lo que se preparó.\n"
            else "Se escribió sin errores, pero no pude releer el destino para comprobarlo.\n")
        if (r.omitidos.isNotEmpty()) {
            sb.append("\nAtención, ${r.omitidos.size} elemento(s) con problemas:\n")
            for (o in r.omitidos.take(InformeRestauracion.MAX_DETALLE)) sb.append("• ").append(o).append('\n')
            if (r.omitidos.size > InformeRestauracion.MAX_DETALLE) sb.append("… y ${r.omitidos.size - InformeRestauracion.MAX_DETALLE} más.\n")
        }
        return sb.toString()
    }

    fun dialogoExportado(activity: Activity, r: Backup.Result) {
        val titulo = if (r.omitidos.isNotEmpty()) "Respaldo con omisiones" else if (r.verificado) "Respaldo listo" else "Respaldo sin comprobar"
        AlertDialog.Builder(activity).setTitle(titulo).setMessage(resumenExportacion(r)).setPositiveButton("Cerrar", null).show()
    }

    /** Resumen de una restauración: qué se verificó, cuántos ajustes y archivos se restauraron y cuántos no (por categoría), y dónde quedó lo anterior. */
    fun resumen(r: Backup.Result): String {
        val inf = r.informe
        val sb = StringBuilder(inf?.resumen() ?: "Se recuperaron ${r.prefs} ajustes y ${r.files} archivos.\n")
        sb.append(if (r.verificado) "Las sumas de verificación del respaldo coinciden (archivos y ajustes).\n" else "Este respaldo NO se pudo verificar por completo (ver abajo): se revisó su estructura y sus límites.\n")
        for (a in r.advertencias) sb.append("• ").append(a).append('\n')
        if (inf != null && inf.total > 0) sb.append("Toca «Ver detalle» para ver cada elemento y su motivo.\n")
        if (r.previo != null) sb.append("Lo que había antes se guardó por 7 días por si necesitas volver atrás.\n")
        return sb.toString()
    }

    /** Diálogo de «Respaldo restaurado». Con elementos omitidos añade «Ver detalle», que NO cierra este diálogo. */
    fun dialogoRestaurado(activity: Activity, r: Backup.Result, texto: String, alElegir: () -> Unit, alAhoraNo: () -> Unit) {
        val inf = r.informe
        val b = AlertDialog.Builder(activity).setTitle(if (inf?.conAvisos == true) "Respaldo restaurado con avisos" else "Respaldo restaurado").setMessage(texto)
            .setPositiveButton("Elegir carpeta") { _, _ -> alElegir() }
            .setNegativeButton("Ahora no") { _, _ -> alAhoraNo() }
            .setCancelable(false)
        if (inf != null && inf.total > 0) b.setNeutralButton("Ver detalle", null)
        val d = b.show()
        if (inf != null && inf.total > 0) d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { verDetalle(activity, inf) }
    }

    fun verDetalle(activity: Activity, inf: InformeRestauracion) {
        AlertDialog.Builder(activity).setTitle("Omisiones y avisos").setMessage(inf.detalle()).setPositiveButton("Cerrar", null).show()
    }

    // ---------------------------------------------------------------- Revisión de canciones pendientes, una por una

    /** La cola en curso, a través de su dueño. Todo se llama en el hilo de la pantalla y avisa en él (null = guardado confirmado). */
    interface CambioEnCola {
        fun enMemoria(): List<String>?
        fun cambiar(p: Pendiente, mostrada: Candidate, alTerminar: (Motivo?) -> Unit)
        fun reintentar(p: Pendiente, alTerminar: (Motivo?) -> Unit)
        /** Desde una pantalla sin reproductor: cómo llegar a la que sí puede cambiar la cola. null = es esta. */
        val irAlReproductor: (() -> Unit)? get() = null
    }

    @Volatile private var cargando = false

    private fun repo(activity: Activity) = PlaylistRepo(java.io.File(activity.filesDir, "playlists"), activity.filesDir)

    /**
     * Revisión de canciones pendientes, UNA por UNA. Ninguna se cambia sola. «Dejar pendiente» y «No está en mi música»
     * nunca tocan la lista.
     */
    fun revisarPendientes(activity: Activity, cola: CambioEnCola, soloLista: String? = null, alTerminar: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed || cargando) return
        cargando = true
        val memoria = cola.enMemoria()          // en el hilo del reproductor, antes de leer el disco en segundo plano
        Thread {
            val r = runCatching {
                RevisionPendientes.reconciliar(activity.filesDir, Backup.colaEnDisco(activity), memoria)
                val repo = repo(activity)
                val l = AccesoPendientes.vigentes(Backup.pendientes(activity), repo, soloLista)
                l to l.map { it.lista }.distinct().associateWith { AccesoPendientes.nombreVisible(repo, it) }
            }.getOrNull()
            activity.runOnUiThread {
                cargando = false
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (r == null) { Toast.makeText(activity, "No pude leer la revisión", Toast.LENGTH_LONG).show(); alTerminar() }
                else mostrar(activity, cola, soloLista, r.first, r.second, alTerminar)
            }
        }.start()
    }

    private fun mostrar(activity: Activity, cola: CambioEnCola, soloLista: String?, todas: List<Pendiente>, nombres: Map<String, String>, alTerminar: () -> Unit) {
        if (todas.isEmpty()) { alTerminar(); return }
        val etiquetas = todas.map { p ->
            val marca = when {
                p.solicitada != null -> " · cambio sin guardar"
                p.candidatas.isEmpty() -> " · sin archivo que proponer"
                p.candidatas.size > 1 -> " · varias posibles"
                else -> ""
            }
            "${nombres[p.lista]} · posición ${p.indice + 1} · ${p.nombre ?: p.referencia?.titulo ?: "sin nombre"}$marca"
        }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle("Canciones por revisar (${todas.size})")
            .setItems(etiquetas) { _, i -> abrir(activity, todas[i], cola) { revisarPendientes(activity, cola, soloLista, alTerminar) } }
            .setNegativeButton("Cerrar") { _, _ -> alTerminar() }
            .setCancelable(false)
            .show()
    }

    private fun abrir(activity: Activity, p: Pendiente, cola: CambioEnCola, volver: () -> Unit) {
        val enCola = p.lista == PlaylistRepo.CURRENT
        if (enCola && cola.enMemoria() == null) return sinReproductor(activity, cola, volver)
        val disco = Backup.urisEnDisco(activity, p.lista)
        val memoria = if (enCola) cola.enMemoria() else null
        when (RevisionPendientes.estado(p, disco, memoria)) {
            EstadoCambio.SOLO_EN_MEMORIA -> sinGuardar(activity, p, cola, volver)
            EstadoCambio.ENTRADA_CAMBIADA, EstadoCambio.SIN_DATOS -> obsoleta(activity, p, volver)
            EstadoCambio.NO_APLICADO, EstadoCambio.PERSISTIDO -> detalle(activity, p, cola, volver)
        }
    }

    /** Una canción de la cola activa no se decide sin su dueño: ni se compara ni se descarta. */
    private fun sinReproductor(activity: Activity, cola: CambioEnCola, volver: () -> Unit) {
        val ir = cola.irAlReproductor
        val b = AlertDialog.Builder(activity).setTitle("Es de la cola actual").setCancelable(false)
            .setMessage(if (ir != null) "La cola que suena se revisa desde la pantalla principal." else "El reproductor todavía no está conectado. Inténtalo en un momento.")
            .setNegativeButton("Dejar pendiente") { _, _ -> volver() }
        if (ir != null) b.setPositiveButton("Ir a revisarla") { _, _ -> ir() }
        b.show()
    }

    private fun sinGuardar(activity: Activity, p: Pendiente, cola: CambioEnCola, volver: () -> Unit) {
        AlertDialog.Builder(activity).setTitle("Cambio sin guardar").setCancelable(false)
            .setMessage(Motivo.SIN_GUARDAR.texto)
            .setPositiveButton("Reintentar guardado") { _, _ -> cola.reintentar(p) { terminado(activity, it, volver) } }
            .setNegativeButton("Dejar pendiente") { _, _ -> volver() }
            .show()
    }

    private fun obsoleta(activity: Activity, p: Pendiente, volver: () -> Unit) {
        AlertDialog.Builder(activity).setTitle("La lista cambió").setCancelable(false)
            .setMessage("La posición ${p.indice + 1} de «${AccesoPendientes.nombreVisible(repo(activity), p.lista)}» ya no es la que se revisó. No la cambiaré. " +
                "Puedes quitarla de la revisión; si la canción sigue sin abrirse, volverá a aparecer al reconectar la carpeta.")
            .setPositiveButton("Quitar de la revisión") { _, _ -> Backup.quitarPendiente(activity, p); volver() }
            .setNegativeButton("Dejar pendiente") { _, _ -> volver() }
            .show()
    }

    private fun detalle(activity: Activity, p: Pendiente, cola: CambioEnCola, volver: () -> Unit) {
        val ref = p.referencia ?: TrackMeta(p.uriOriginal, p.nombre)
        val sb = StringBuilder("No cambié nada por mi cuenta.\n\nCanción original:\n")
        sb.append(Presentacion.texto(Presentacion.referencia(p, AccesoPendientes.nombreVisible(repo(activity), p.lista)))).append("\n")
        if (p.candidatas.isEmpty()) sb.append("\nNo hay ningún archivo que proponer.\n").append(p.motivo).append('\n')
        p.candidatas.forEachIndexed { i, c -> sb.append("\n").append(Presentacion.detalle(i + 1, p.referencia, ref, c)).append("\n") }
        if (p.anteriores.isNotEmpty()) {
            sb.append("\nPropuestas anteriores (ya no vigentes, no se pueden elegir):\n")
            for (c in p.anteriores) sb.append(c.nombre).append(" · ").append(Presentacion.tamano(c.bytes)).append(" · ").append(Ubicacion.de(c.uri)).append('\n')
        }
        val b = AlertDialog.Builder(activity).setTitle("Revisar canción").setMessage(sb.toString()).setCancelable(false)
            .setNegativeButton("Dejar pendiente") { _, _ -> volver() }
            .setNeutralButton("No está en mi música") { _, _ -> sinLocalizar(activity, p, volver) }
        if (p.candidatas.isNotEmpty()) b.setPositiveButton("Elegir archivo") { _, _ -> elegir(activity, p, ref, cola, volver) }
        b.show()
    }

    private fun elegir(activity: Activity, p: Pendiente, ref: TrackMeta, cola: CambioEnCola, volver: () -> Unit) {
        val etiquetas = p.candidatas.mapIndexed { i, c -> Presentacion.opcion(i + 1, ref, c) }.toTypedArray()
        AlertDialog.Builder(activity).setTitle("¿Qué archivo corresponde?").setCancelable(false)
            .setItems(etiquetas) { _, i -> confirmarCambio(activity, p, p.candidatas[i], ref, cola, volver) }
            .setNegativeButton("Volver") { _, _ -> volver() }
            .show()
    }

    private fun confirmarCambio(activity: Activity, p: Pendiente, c: Candidate, ref: TrackMeta, cola: CambioEnCola, volver: () -> Unit) {
        AlertDialog.Builder(activity).setTitle("¿Cambiar esta canción?").setCancelable(false)
            .setMessage(Presentacion.confirmacion(p, ref, p.candidatas.indexOf(c) + 1, c))
            .setPositiveButton("Cambiar esta canción") { _, _ ->
                if (p.lista == PlaylistRepo.CURRENT) cola.cambiar(p, c) { terminado(activity, it, volver) }
                else aplicarEnArchivo(activity, p, c, volver)
            }
            .setNegativeButton("Cancelar") { _, _ -> volver() }
            .show()
    }

    /** Lista guardada (no la cola en curso): se hace en un hilo de fondo y se verifica en disco dentro de Backup. */
    private fun aplicarEnArchivo(activity: Activity, p: Pendiente, c: Candidate, volver: () -> Unit) {
        Thread {
            val motivo: Motivo? = runCatching { Backup.confirmarUna(activity, p, c) }.fold(
                onSuccess = { (it as? RevisionPendientes.Resultado.NoAplicada)?.motivo },
                onFailure = { Motivo.ESCRITURA_FALLIDA },
            )
            activity.runOnUiThread { terminado(activity, motivo, volver) }
        }.start()
    }

    private fun sinLocalizar(activity: Activity, p: Pendiente, volver: () -> Unit) {
        AlertDialog.Builder(activity).setTitle("¿Dejar esta canción como está?").setCancelable(false)
            .setMessage("La lista no cambia: la canción se quita de la revisión y se queda tal cual. Si sigue sin abrirse, " +
                "volverá a aparecer al reconectar la carpeta.")
            .setPositiveButton("Sí, dejarla") { _, _ -> Backup.quitarPendiente(activity, p); volver() }
            .setNegativeButton("Cancelar") { _, _ -> volver() }
            .show()
    }

    private fun terminado(activity: Activity, motivo: Motivo?, volver: () -> Unit) {
        Toast.makeText(activity, motivo?.texto ?: "Canción cambiada. Ninguna otra se tocó.", Toast.LENGTH_LONG).show()
        volver()
    }
}
