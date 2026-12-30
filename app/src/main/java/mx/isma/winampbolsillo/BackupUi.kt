package mx.isma.winampbolsillo

import android.app.Activity
import android.app.AlertDialog
import android.widget.Toast

/** Diálogos pequeños del respaldo. Solo muestran texto y llaman a Backup; la lógica está en BackupCore.kt y RevisionPendientes.kt. */
object BackupUi {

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
        val b = AlertDialog.Builder(activity).setTitle("Respaldo restaurado").setMessage(texto)
            .setPositiveButton("Elegir carpeta") { _, _ -> alElegir() }
            .setNegativeButton("Ahora no") { _, _ -> alAhoraNo() }
            .setCancelable(false)
        if (inf != null && inf.total > 0) b.setNeutralButton("Ver detalle", null)
        val d = b.show()
        if (inf != null && inf.total > 0) d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { verDetalle(activity, inf) }
    }

    fun verDetalle(activity: Activity, inf: InformeRestauracion) {
        AlertDialog.Builder(activity).setTitle("Lo que no se restauró").setMessage(inf.detalle()).setPositiveButton("Cerrar", null).show()
    }

    // ---------------------------------------------------------------- Revisión de canciones pendientes, una por una

    /** La cola en curso, a través de su dueño. Todo se llama en el hilo de la pantalla y avisa en él (null = guardado confirmado). */
    interface CambioEnCola {
        fun enMemoria(): List<String>?
        fun cambiar(p: Pendiente, mostrada: Candidate, alTerminar: (Motivo?) -> Unit)
        fun reintentar(p: Pendiente, alTerminar: (Motivo?) -> Unit)
    }

    /**
     * Revisión de canciones pendientes, UNA por UNA. Ninguna se cambia sola. «Dejar pendiente» y «No está en mi música»
     * nunca tocan la lista.
     */
    fun revisarPendientes(activity: Activity, cola: CambioEnCola, alTerminar: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val todas = RevisionPendientes.reconciliar(activity.filesDir, Backup.colaEnDisco(activity), cola.enMemoria())
            .sortedWith(compareBy({ it.lista }, { it.indice }))
        if (todas.isEmpty()) { alTerminar(); return }
        val etiquetas = todas.map { p ->
            val marca = when {
                p.solicitada != null -> " · cambio sin guardar"
                p.candidatas.isEmpty() -> " · sin archivo que proponer"
                p.candidatas.size > 1 -> " · varias posibles"
                else -> ""
            }
            "${p.lista.removeSuffix(".json")} · posición ${p.indice + 1} · ${p.nombre ?: "sin nombre"}$marca"
        }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle("Canciones por revisar (${todas.size})")
            .setItems(etiquetas) { _, i -> abrir(activity, todas[i], cola) { revisarPendientes(activity, cola, alTerminar) } }
            .setNegativeButton("Cerrar") { _, _ -> alTerminar() }
            .setCancelable(false)
            .show()
    }

    private fun abrir(activity: Activity, p: Pendiente, cola: CambioEnCola, volver: () -> Unit) {
        val enCola = p.lista == PlaylistRepo.CURRENT
        val disco = Backup.urisEnDisco(activity, p.lista)
        val memoria = if (enCola) cola.enMemoria() else null
        when (RevisionPendientes.estado(p, disco, memoria)) {
            EstadoCambio.SOLO_EN_MEMORIA -> sinGuardar(activity, p, cola, volver)
            EstadoCambio.ENTRADA_CAMBIADA, EstadoCambio.SIN_DATOS -> obsoleta(activity, p, volver)
            EstadoCambio.NO_APLICADO, EstadoCambio.PERSISTIDO -> detalle(activity, p, cola, volver)
        }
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
            .setMessage("La posición ${p.indice + 1} de «${p.lista.removeSuffix(".json")}» ya no es la que se revisó. No la cambiaré. " +
                "Puedes quitarla de la revisión; si la canción sigue sin abrirse, volverá a aparecer al reconectar la carpeta.")
            .setPositiveButton("Quitar de la revisión") { _, _ -> Backup.quitarPendiente(activity, p); volver() }
            .setNegativeButton("Dejar pendiente") { _, _ -> volver() }
            .show()
    }

    private fun detalle(activity: Activity, p: Pendiente, cola: CambioEnCola, volver: () -> Unit) {
        val ref = p.referencia ?: TrackMeta(p.uriOriginal, p.nombre)
        val sb = StringBuilder("No cambié nada por mi cuenta.\n\nCanción original:\n")
        sb.append(lineasTexto(Presentacion.referencia(p))).append("\n")
        if (p.candidatas.isEmpty()) sb.append("\nNo encontré ningún archivo que proponer en la última revisión.\n")
        p.candidatas.forEachIndexed { i, c ->
            sb.append("\nCandidata ${i + 1}: ${c.nombre}\n")
            sb.append(lineasTexto(Presentacion.candidata(p.referencia, c))).append("\n")
            sb.append(EvidenciaIdentidad.texto(EvidenciaIdentidad.de(ref, c), ref)).append("\n")
        }
        if (p.anteriores.isNotEmpty()) {
            sb.append("\nPropuestas anteriores (ya no vigentes, no se pueden elegir):\n")
            for (c in p.anteriores) sb.append(c.nombre).append(" · ").append(Presentacion.tamano(c.bytes)).append('\n')
        }
        val b = AlertDialog.Builder(activity).setTitle("Revisar canción").setMessage(sb.toString()).setCancelable(false)
            .setNegativeButton("Dejar pendiente") { _, _ -> volver() }
            .setNeutralButton("No está en mi música") { _, _ -> sinLocalizar(activity, p, volver) }
        if (p.candidatas.isNotEmpty()) b.setPositiveButton("Elegir archivo") { _, _ -> elegir(activity, p, ref, cola, volver) }
        b.show()
    }

    private fun elegir(activity: Activity, p: Pendiente, ref: TrackMeta, cola: CambioEnCola, volver: () -> Unit) {
        val etiquetas = p.candidatas.map { c ->
            val corto = when (EvidenciaIdentidad.de(ref, c)) {
                Evidencia.PARCIAL -> "pista parcial"
                Evidencia.INSUFICIENTE -> "identidad no confirmada"
                Evidencia.CONTRADICE -> "datos distintos"
            }
            "${c.nombre} · $corto"
        }.toTypedArray()
        AlertDialog.Builder(activity).setTitle("¿Qué archivo corresponde?").setCancelable(false)
            .setItems(etiquetas) { _, i -> confirmarCambio(activity, p, p.candidatas[i], ref, cola, volver) }
            .setNegativeButton("Volver") { _, _ -> volver() }
            .show()
    }

    private fun confirmarCambio(activity: Activity, p: Pendiente, c: Candidate, ref: TrackMeta, cola: CambioEnCola, volver: () -> Unit) {
        val evidencia = EvidenciaIdentidad.texto(EvidenciaIdentidad.de(ref, c), ref)
        AlertDialog.Builder(activity).setTitle("¿Cambiar esta canción?").setCancelable(false)
            .setMessage("Solo cambiará la canción de la posición ${p.indice + 1} de «${p.lista.removeSuffix(".json")}» " +
                "(${p.nombre ?: "sin nombre"}) por «${c.nombre}». Ninguna otra canción cambia.\n\n$evidencia")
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

    private fun lineasTexto(lineas: List<Linea>): String = lineas.joinToString("\n") { l ->
        val estado = when (l.estado) {
            EstadoDato.COINCIDE -> " (coincide)"
            EstadoDato.NO_COINCIDE -> " (no coincide)"
            EstadoDato.DATO, EstadoDato.DESCONOCIDO -> ""
        }
        "${l.etiqueta}: ${l.valor}$estado"
    }
}
