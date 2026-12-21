package mx.isma.winampbolsillo

import android.app.Activity
import android.app.AlertDialog

/** Diálogos pequeños del respaldo. Solo muestran texto y llaman a Backup; la lógica está en BackupCore.kt. */
object BackupUi {

    /** Resumen de una restauración: qué se verificó, qué se ignoró y dónde quedó lo anterior. */
    fun resumen(r: Backup.Result): String {
        val sb = StringBuilder("Se recuperaron ${r.prefs} ajustes y ${r.files} archivos.\n")
        sb.append(if (r.verificado) "Las sumas de verificación del respaldo coinciden (archivos y ajustes).\n" else "Este respaldo NO se pudo verificar por completo (ver abajo): se revisó su estructura y sus límites.\n")
        for (a in r.advertencias) sb.append("• ").append(a).append('\n')
        if (r.ignoradas.isNotEmpty()) sb.append("Se ignoraron ${r.ignoradas.size} elementos que no son seguros o no son de esta versión.\n")
        if (r.previo != null) sb.append("Lo que había antes se guardó por 7 días por si necesitas volver atrás.\n")
        return sb.toString()
    }

    /**
     * Después de reconectar: NINGUNA canción se cambió sola. Aquí la persona decide, en dos niveles:
     *  1) las que coinciden en nombre, tamaño y huella parcial (evidencia fuerte, pero parcial, no una identidad);
     *  2) las que solo coinciden por nombre, con una advertencia explícita.
     * Las ambiguas (varios archivos posibles) nunca se aceptan aquí; quedan como estaban.
     */
    fun confirmarPendientes(activity: Activity, alTerminar: () -> Unit) {
        val todas = Backup.pendientes(activity)
        if (todas.isEmpty()) { alTerminar(); return }
        val unicas = todas.filter { it.veredicto == Veredicto.CONFIRMAR && it.candidatas.size == 1 }
        val fuertes = unicas.count { it.nivel == Nivel.FUERTE }
        val debiles = unicas.size - fuertes
        val ambiguas = todas.count { it.veredicto == Veredicto.AMBIGUA }
        val msg = StringBuilder("No cambié ninguna canción por mi cuenta.\n\n")
        if (fuertes > 0) msg.append("$fuertes canciones tienen un archivo con el mismo nombre, tamaño y huella parcial (los primeros y últimos 64 KB). Es una buena pista, pero no prueba que sea exactamente la misma versión.\n")
        if (debiles > 0) msg.append("$debiles canciones solo coinciden por nombre.\n")
        if (ambiguas > 0) msg.append("$ambiguas canciones tienen varios archivos posibles; se quedan como estaban.\n")
        val b = AlertDialog.Builder(activity).setTitle("Canciones por confirmar").setMessage(msg.toString()).setCancelable(false)
        if (fuertes > 0) b.setPositiveButton("Confirmar las $fuertes") { _, _ -> aplicar(activity, true) { preguntarDebiles(activity, debiles, alTerminar) } }
        else if (debiles > 0) b.setPositiveButton("Revisar las $debiles") { _, _ -> preguntarDebiles(activity, debiles, alTerminar) }
        b.setNegativeButton(if (fuertes + debiles > 0) "No, dejarlas" else "Entendido") { _, _ -> alTerminar() }
        b.show()
    }

    private fun preguntarDebiles(activity: Activity, debiles: Int, alTerminar: () -> Unit) {
        if (debiles <= 0) { alTerminar(); return }
        AlertDialog.Builder(activity).setTitle("¿Aceptar $debiles canciones solo por nombre?")
            .setMessage("No hay forma de comprobar que sean la misma versión de la canción: solo el nombre del archivo coincide. " +
                "Acepta únicamente si en tu música no tienes versiones distintas con el mismo nombre.")
            .setPositiveButton("Sí, aceptarlas") { _, _ -> aplicar(activity, false) { alTerminar() } }
            .setNegativeButton("No, dejarlas") { _, _ -> alTerminar() }
            .setCancelable(false).show()
    }

    private fun aplicar(activity: Activity, soloFuertes: Boolean, despues: () -> Unit) {
        Thread {
            val r = runCatching { Backup.confirmar(activity, soloFuertes) }
            activity.runOnUiThread {
                val m = r.fold({ "Se enlazaron $it canciones" }, { "No se pudo confirmar: ${it.message}" })
                android.widget.Toast.makeText(activity, m, android.widget.Toast.LENGTH_LONG).show()
                despues()
            }
        }.start()
    }
}
