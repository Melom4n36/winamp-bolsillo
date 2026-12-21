package mx.isma.winampbolsillo

import android.app.Activity
import android.app.AlertDialog

/** Diálogos pequeños del respaldo. Solo muestran texto y llaman a Backup; la lógica está en BackupCore.kt. */
object BackupUi {

    /** Resumen de una restauración: qué se verificó, qué se ignoró y dónde quedó lo anterior. */
    fun resumen(r: Backup.Result): String {
        val sb = StringBuilder("Se recuperaron ${r.prefs} ajustes y ${r.files} archivos.\n")
        sb.append(if (r.verificado) "Las sumas de verificación del respaldo coinciden.\n" else "Respaldo anterior: se revisó su estructura, pero no trae sumas para comprobar su contenido.\n")
        for (a in r.advertencias.filter { !it.startsWith("Respaldo anterior") }) sb.append("• ").append(a).append('\n')
        if (r.ignoradas.isNotEmpty()) sb.append("Se ignoraron ${r.ignoradas.size} elementos que no son seguros o no son de esta versión.\n")
        if (r.previo != null) sb.append("Lo que había antes se guardó por 7 días por si necesitas volver atrás.\n")
        return sb.toString()
    }

    /**
     * Después de reconectar: si quedaron canciones por confirmar, explica cuántas y ofrece aceptar las que tienen
     * UNA sola candidata con el mismo nombre. Las ambiguas nunca se aceptan aquí.
     */
    fun confirmarPendientes(activity: Activity, alTerminar: () -> Unit) {
        val todas = Backup.pendientes(activity)
        val unicas = todas.count { it.veredicto == Veredicto.CONFIRMAR && it.candidatas.size == 1 }
        val ambiguas = todas.count { it.veredicto == Veredicto.AMBIGUA }
        if (todas.isEmpty()) { alTerminar(); return }
        val msg = StringBuilder()
        msg.append("No cambié ninguna canción por otra sin preguntarte.\n\n")
        if (unicas > 0) msg.append("$unicas canciones tienen un solo archivo con el mismo nombre en esa carpeta, pero no hay forma de comprobar que sea la misma versión.\n")
        if (ambiguas > 0) msg.append("$ambiguas canciones tienen varios archivos posibles; esas se quedan como estaban hasta que se puedan revisar una por una.\n")
        val b = AlertDialog.Builder(activity).setTitle("Canciones por confirmar").setMessage(msg.toString()).setCancelable(false)
        if (unicas > 0) b.setPositiveButton("Aceptar las $unicas") { _, _ ->
            Thread {
                val n = runCatching { Backup.confirmarUnicas(activity) }.getOrDefault(0)
                activity.runOnUiThread { android.widget.Toast.makeText(activity, "Se enlazaron $n canciones", android.widget.Toast.LENGTH_LONG).show(); alTerminar() }
            }.start()
        }
        b.setNegativeButton(if (unicas > 0) "No, dejarlas" else "Entendido") { _, _ -> alTerminar() }
        b.show()
    }
}
