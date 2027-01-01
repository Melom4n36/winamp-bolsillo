package mx.isma.winampbolsillo

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.UUID

/** [clave] distingue el estado guardado y las copias preparadas de cada formato. */
class FormatoExportacion(val extension: String, val clave: String, val preguntaCarpeta: Boolean) {
    companion object {
        val M3U = FormatoExportacion("m3u8", "export", true)
        val CSV = FormatoExportacion("csv", "exportCsv", false)
    }
}

/**
 * Exportar una playlist. Cada exportación es una OPERACIÓN con identificador propio y copia preparada propia
 * («exportar-<id>.m3u8»): la vista previa, el nombre, el contenido y el resultado del selector salen siempre de la misma.
 * La asociación se guarda al recrear la pantalla. Un trabajo que llega tarde solo puede borrar SU archivo.
 *
 * Debe crearse como campo de la actividad (registra los selectores).
 */
class ExportacionUi(
    private val activity: ComponentActivity,
    /** Prepara el contenido completo, sin tocar la lista ni la cola. Se llama en segundo plano. */
    private val preparar: (archivo: String, nombre: String, raiz: Uri?) -> ListaExportable?,
    private val enSegundoPlano: (() -> Unit) -> Unit = { Thread { it() }.start() },
    private val formato: FormatoExportacion = FormatoExportacion.M3U,
) {
    private enum class Fase { MODO, CARPETA, PREPARANDO, VISTA, DESTINO }

    private class Operacion(val id: String, val archivo: String, val nombre: String, var fase: Fase, var raiz: String? = null, var resumen: String? = null)

    private var actual: Operacion? = null

    private val carpetaRaiz = activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        val op = actual
        if (op != null && op.fase == Fase.CARPETA) {
            if (tree == null) descartar(op) else prepararAhora(op, tree)
        }
    }

    private val destino = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u: Uri? ->
        val op = actual?.takeIf { it.fase == Fase.DESTINO }
        if (op == null) {
            if (u != null) aviso("No se exportó", "Se perdió la operación y no se escribió nada. El archivo elegido puede haber quedado vacío; vuelve a exportar.")
        } else if (u == null) descartar(op)
        else { actual = null; escribir(op, u) }
    }

    private fun copia(id: String) = File(activity.cacheDir, "exportar-$id.${formato.extension}")
    private fun nuevoId() = UUID.randomUUID().toString()
    private fun vivo() = !activity.isFinishing && !activity.isDestroyed

    private fun descartar(op: Operacion) {
        copia(op.id).delete()
        if (actual?.id == op.id) actual = null
    }

    private fun aviso(titulo: String, texto: String) {
        AlertDialog.Builder(activity).setTitle(titulo).setMessage(texto).setPositiveButton("Cerrar", null).show()
    }

    fun iniciar(archivo: String, nombre: String) {
        val previa = actual
        if (previa != null && (previa.fase == Fase.CARPETA || previa.fase == Fase.DESTINO)) {
            Toast.makeText(activity, "Termina primero la exportación de «${previa.nombre}».", Toast.LENGTH_LONG).show()
            return
        }
        if (previa != null) descartar(previa)
        val op = Operacion(nuevoId(), archivo, nombre, Fase.MODO)
        actual = op
        if (formato.preguntaCarpeta) preguntarModo(op) else prepararAhora(op, null)
    }

    private fun preguntarModo(op: Operacion) {
        AlertDialog.Builder(activity).setTitle("Exportar «${op.nombre}»")
            .setMessage("Se crea un archivo .m3u8 (UTF-8). Si eliges la carpeta donde está tu música, las canciones que estén dentro se escriben con ruta relativa a ella.")
            .setPositiveButton("Elegir carpeta") { _, _ -> if (actual?.id == op.id) { op.fase = Fase.CARPETA; lanzar(op) { carpetaRaiz.launch(null) } } }
            .setNeutralButton("Sin carpeta") { _, _ -> if (actual?.id == op.id) prepararAhora(op, null) }
            .setNegativeButton("Cancelar") { _, _ -> descartar(op) }
            .setOnCancelListener { descartar(op) }
            .show()
    }

    private fun lanzar(op: Operacion, abrir: () -> Unit) {
        try { abrir() } catch (e: ActivityNotFoundException) {
            descartar(op)
            aviso("No se exportó", "No hay una aplicación de Android para elegir carpetas o guardar archivos.")
        }
    }

    private fun prepararAhora(op: Operacion, raiz: Uri?) {
        op.fase = Fase.PREPARANDO
        op.raiz = raiz?.toString()
        Toast.makeText(activity, "Preparando «${op.nombre}»…", Toast.LENGTH_SHORT).show()
        val archivo = copia(op.id)
        enSegundoPlano {
            val r = runCatching { preparar(op.archivo, op.nombre, raiz)?.also { archivo.writeBytes(it.bytes) } }
            activity.runOnUiThread {
                // Superada por otra operación o por otra pantalla: solo se borra lo propio y no se muestra nada.
                if (actual?.id != op.id || !vivo()) { archivo.delete(); return@runOnUiThread }
                val x = r.getOrNull()
                if (x == null) {
                    descartar(op)
                    aviso("No se exportó", (r.exceptionOrNull() as? BackupException)?.message ?: "No pude preparar «${op.nombre}».")
                } else {
                    op.fase = Fase.VISTA
                    op.resumen = x.resumen()
                    vistaPrevia(op)
                }
            }
        }
    }

    private fun vistaPrevia(op: Operacion) {
        AlertDialog.Builder(activity).setTitle("Antes de guardar «${op.nombre}»").setMessage(op.resumen)
            .setPositiveButton("Guardar archivo") { _, _ ->
                if (actual?.id == op.id) { op.fase = Fase.DESTINO; lanzar(op) { destino.launch(ExportacionM3u.nombreArchivo(op.nombre, formato.extension)) } }
            }
            .setNegativeButton("Cancelar") { _, _ -> descartar(op) }
            .setOnCancelListener { descartar(op) }
            .show()
    }

    private fun escribir(op: Operacion, u: Uri) {
        enSegundoPlano {
            val archivo = copia(op.id)
            val bytes = runCatching { archivo.readBytes() }.getOrNull()
            val error = if (bytes == null || bytes.isEmpty()) "Se perdió la copia preparada. La exportación no se completó; vuelve a intentarlo."
                else ExportacionM3u.escribir(bytes) { activity.contentResolver.openOutputStream(u, "wt") }
            archivo.delete()
            activity.runOnUiThread {
                val texto = if (error == null) "Playlist «${op.nombre}» exportada" else "«${op.nombre}»: $error"
                if (!vivo()) Toast.makeText(activity.applicationContext, texto, Toast.LENGTH_LONG).show()
                else if (error != null) aviso("No se exportó", texto)
                else Toast.makeText(activity, texto, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun guardar(estado: Bundle) {
        val op = actual ?: return
        estado.putString(formato.clave + "Id", op.id)
        estado.putString(formato.clave + "Archivo", op.archivo)
        estado.putString(formato.clave + "Nombre", op.nombre)
        estado.putString(formato.clave + "Fase", op.fase.name)
        op.raiz?.let { estado.putString(formato.clave + "Raiz", it) }
        op.resumen?.let { estado.putString(formato.clave + "Resumen", it) }
    }

    /** Se llama al final de onCreate. Con un selector abierto no se hace nada: su resultado llega a esta instancia. */
    fun restaurar(estado: Bundle?) {
        val id = estado?.getString(formato.clave + "Id") ?: return
        val fase = Fase.values().firstOrNull { it.name == estado.getString(formato.clave + "Fase") } ?: return
        val archivo = estado.getString(formato.clave + "Archivo") ?: return
        val nombre = estado.getString(formato.clave + "Nombre") ?: return
        val op = Operacion(id, archivo, nombre, fase, estado.getString(formato.clave + "Raiz"), estado.getString(formato.clave + "Resumen"))
        actual = op
        when {
            fase == Fase.MODO -> preguntarModo(op)
            fase == Fase.VISTA && copia(id).isFile -> vistaPrevia(op)
            fase == Fase.VISTA || fase == Fase.PREPARANDO -> {
                // El trabajo anterior pertenecía a la pantalla destruida: se repite como operación nueva.
                copia(id).delete()
                val nueva = Operacion(nuevoId(), archivo, nombre, Fase.PREPARANDO, op.raiz)
                actual = nueva
                prepararAhora(nueva, op.raiz?.let { Uri.parse(it) })
            }
        }
    }
}
