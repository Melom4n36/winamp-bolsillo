package mx.isma.winampbolsillo

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/*
 * Armar y entregar un respaldo (KOS-04) y llevar en él las revisiones pendientes (KOS-13). Lógica pura.
 * El respaldo se arma en una carpeta privada, se comprueba con el MISMO validador que usa la restauración y solo
 * entonces se copia al destino que eligió la persona.
 */

class Omision(val nombre: String, val motivo: String)

class Armado(val archivos: Int, val omisiones: List<Omision>)

/** Los mismos topes que exige [BackupValidator]; las pruebas usan valores chicos. */
class LimitesRespaldo(
    val entradas: Int = BackupLimits.MAX_ENTRADAS, val total: Long = BackupLimits.MAX_TOTAL,
    val entrada: Long = BackupLimits.MAX_ENTRADA, val json: Long = BackupLimits.MAX_JSON.toLong(),
)

enum class Entrega { CONFIRMADA, SIN_COMPROBAR }

/** Copia como mucho [max] bytes; si hay más, falla sin seguir leyendo. */
fun copiarAcotado(entrada: InputStream, salida: OutputStream, max: Long): Long {
    val b = ByteArray(64 * 1024); var total = 0L
    while (true) {
        val n = entrada.read(b)
        if (n < 0) return total
        total += n
        if (total > max) throw BackupException("limite", "El archivo es demasiado grande")
        salida.write(b, 0, n)
    }
}

/** Decide qué nombres caben en un respaldo. Lógica pura: no depende de lo que permita el disco donde corre. */
class NombresRespaldo {
    private val vistos = HashSet<String>()

    /** null = entra; si no, el motivo para la persona. [ruta] es «carpeta/archivo». */
    fun motivoParaOmitir(ruta: String): String? = when {
        runCatching { BackupValidator.limpiarNombre(ruta) }.getOrNull() != ruta -> "nombre no admitido en un respaldo"
        !vistos.add(ruta.lowercase()) -> "otro archivo se llama igual salvo mayúsculas"
        else -> null
    }
}

object ArmadoRespaldo {
    private fun temporal(n: String) = n.startsWith(".") || n.endsWith(".tmp") || n.endsWith(".bak") || n.endsWith(".old")

    /**
     * Copia coherente de lo que cambia a menudo: listas, cola y pendientes. Se llama con la compuerta y el candado de
     * listas tomados. No modifica nada del original. Devuelve lo que no se pudo incluir.
     */
    fun instantanea(filesDir: File, destino: File, maxJson: Long = BackupLimits.MAX_JSON.toLong()): List<Omision> {
        val fuera = ArrayList<Omision>()
        val dir = File(filesDir, "playlists"); val copia = File(destino, "playlists").apply { mkdirs() }
        val todos = dir.listFiles()?.filter { it.isFile } ?: if (dir.exists()) throw BackupException("lectura", "No pude leer tus playlists") else emptyList()
        for (f in todos.sortedBy { it.name }) {
            if (".danada-" in f.name) {
                if (!File(dir, f.name.substringBefore(".danada-")).exists()) fuera.add(Omision(f.name, "lista dañada apartada: no se pudo leer"))
                continue
            }
            if (!f.name.endsWith(".json") || f.name == PendientesRespaldo.ARCHIVO) continue
            if (f.length() > maxJson) { fuera.add(Omision(f.name, "demasiado grande para poder restaurarla")); continue }   // sin leerla
            fun leer(x: File): ByteArray? = runCatching {
                if (x.length() > maxJson) return@runCatching null
                x.readBytes().takeIf { ContenidoRespaldo.motivoInvalido(f.name, it) == null }
            }.getOrNull()
            var b = leer(f)
            if (b == null) {
                b = leer(File(dir, f.name + ".bak"))
                if (b != null) fuera.add(Omision(f.name, "estaba dañada: se incluyó su copia anterior"))
            }
            if (b == null) fuera.add(Omision(f.name, "lista ilegible")) else File(copia, f.name).writeBytes(b)
        }
        val pendientes = PendientesStore.cargarCompletos(filesDir, maxJson)
        if (pendientes == null) fuera.add(Omision("revisiones pendientes", "no se pudieron leer completas"))
        else if (pendientes.isNotEmpty()) {
            val texto = PendientesStore.aTexto(pendientes).toByteArray()
            if (texto.size > maxJson) fuera.add(Omision("revisiones pendientes", "son demasiadas para poder restaurarlas"))
            else File(copia, PendientesRespaldo.ARCHIVO).writeBytes(texto)
        }
        return fuera
    }

    private class Medida(val bytes: Long, val sha256: String, val comprimido: Long)

    private fun medir(f: File): Medida {
        val md = MessageDigest.getInstance("SHA-256")
        var comprimido = 0L
        val cuenta = object : OutputStream() {
            override fun write(b: Int) { comprimido++ }
            override fun write(b: ByteArray, off: Int, len: Int) { comprimido += len }
        }
        var n = 0L
        val def = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            DeflaterOutputStream(cuenta, def).use { d ->
                f.inputStream().use { ins ->
                    val b = ByteArray(64 * 1024)
                    while (true) { val r = ins.read(b); if (r < 0) break; md.update(b, 0, r); d.write(b, 0, r); n += r }
                }
            }
        } finally { def.end() }
        return Medida(n, AtomicFiles.hex(md.digest()), comprimido)
    }

    /**
     * Escribe el .zip en [zipF]. [carpetas]: «dir» → carpeta de la que se toma (en el orden en que importan: si no caben
     * todos, se quedan fuera los últimos). [transformar] permite enriquecer las listas antes de guardarlas.
     */
    fun armar(
        zipF: File, ajustes: ByteArray, carpetas: List<Pair<String, File>>, previas: List<Omision>, appVersion: String,
        trabajo: File, limites: LimitesRespaldo = LimitesRespaldo(), transformar: (File) -> ByteArray = { it.readBytes() },
    ): Armado {
        if (ajustes.size > limites.json) throw BackupException("limite", "Los ajustes son demasiado grandes para respaldarlos")
        val fuera = ArrayList(previas)
        val datos = LinkedHashMap<String, EntryInfo>()
        datos["ajustes.json"] = EntryInfo(ajustes.size.toLong(), AtomicFiles.sha256(ajustes))
        var total = ajustes.size.toLong(); var archivos = 0
        var manifiestoEstimado = 1024L
        val nombres = NombresRespaldo()
        ZipOutputStream(zipF.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("ajustes.json")); zip.write(ajustes); zip.closeEntry()
            for ((d, carpeta) in carpetas) {
                val lista = carpeta.listFiles()
                if (lista == null) { if (carpeta.exists()) fuera.add(Omision(d, "no pude leer la carpeta")); continue }
                for (original in lista.filter { it.isFile }.sortedBy { it.name }) {
                    val nombre = original.name
                    if (temporal(nombre) || ".danada-" in nombre) continue
                    if (d == "playlists" && !nombre.endsWith(".json")) continue
                    if (d == LibroRadio.CARPETA && nombre != LibroRadio.ARCHIVO) continue
                    val ruta = "$d/$nombre"
                    val rechazo = nombres.motivoParaOmitir(ruta)
                    if (rechazo != null) { fuera.add(Omision(ruta, rechazo)); continue }
                    if (original.length() > limites.entrada) { fuera.add(Omision(ruta, "demasiado grande")); continue }
                    if (d == "playlists" && original.length() > limites.json) { fuera.add(Omision(ruta, "demasiado grande para poder restaurarla")); continue }
                    if (datos.size + 1 >= limites.entradas) { fuera.add(Omision(ruta, "el respaldo ya tiene el máximo de archivos")); continue }
                    var f = original; var temporalPropio: File? = null
                    try {
                        if (d == LibroRadio.CARPETA) {
                            // Se guarda una foto legible (el reproductor puede estar anotando un reciente); nunca una dañada.
                            val base = carpeta.parentFile ?: carpeta
                            val sano = runCatching { LibroRadio.leer(original.readText()) }.isSuccess
                            val libro = LibroRadio.deDisco(base)
                            if (libro == null) { fuera.add(Omision(ruta, "emisoras guardadas dañadas: no se pudieron leer")); continue }
                            if (!sano) fuera.add(Omision(ruta, "estaba dañado: se guardó la copia anterior"))
                            val t = File(trabajo, "radio.json")
                            t.writeText(libro.aTexto()); f = t; temporalPropio = t
                        }
                        val medida = try {
                            if (d == "playlists") {
                                val t = File(trabajo, "entrada.json")
                                // Si al añadirle datos pasara del tope que exige restaurar, va tal como está.
                                val enriquecida = transformar(original)
                                t.writeBytes(if (enriquecida.size > limites.json) original.readBytes() else enriquecida)
                                f = t; temporalPropio = t
                            }
                            medir(f)
                        } catch (e: IOException) { fuera.add(Omision(ruta, "no se pudo leer")); continue }
                        val costeManifiesto = ruta.toByteArray().size + 160L
                        if (medida.bytes > limites.entrada) { fuera.add(Omision(ruta, "demasiado grande")); continue }
                        if (total + medida.bytes + manifiestoEstimado + costeManifiesto > limites.total) { fuera.add(Omision(ruta, "no cabe: el respaldo llegó a su tamaño máximo")); continue }
                        // Un archivo que se comprime demasiado lo rechazaría el validador (posible zip bomba): va sin comprimir.
                        val holgado = medida.bytes > BackupLimits.RAZON_LIBRE_HASTA && medida.comprimido > 0 &&
                            medida.bytes / medida.comprimido >= BackupLimits.MAX_RAZON / 2
                        zip.setLevel(if (holgado) Deflater.NO_COMPRESSION else Deflater.DEFAULT_COMPRESSION)
                        zip.putNextEntry(ZipEntry(ruta))
                        val md = MessageDigest.getInstance("SHA-256"); var n = 0L
                        f.inputStream().use { ins -> val b = ByteArray(64 * 1024); while (true) { val r = ins.read(b); if (r < 0) break; zip.write(b, 0, r); md.update(b, 0, r); n += r } }
                        zip.closeEntry()
                        if (n != medida.bytes || AtomicFiles.hex(md.digest()) != medida.sha256)
                            throw BackupException("cambio", "«$nombre» cambió mientras se respaldaba. Vuelve a intentarlo.")
                        datos[ruta] = EntryInfo(n, medida.sha256)
                        total += n; manifiestoEstimado += costeManifiesto; archivos++
                    } finally { temporalPropio?.delete() }
                }
            }
            zip.setLevel(Deflater.DEFAULT_COMPRESSION)
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(BackupValidator.manifiesto(datos, appVersion, mapOf("archivos" to archivos) + IncidenciasRespaldo.conteos(fuera)).toByteArray())
            zip.closeEntry()
        }
        return Armado(archivos, fuera)
    }

    /** Lo armado tiene que pasar exactamente la validación que hará la restauración. */
    fun comprobar(zipF: File): ValidatedBackup = BackupValidator.abrir(zipF).use { BackupValidator.validar(it) }
        .also { v -> v.invalidas.keys.firstOrNull()?.let { throw BackupException("contenido", "El respaldo preparado tiene «$it» que no se podría restaurar. No lo guardé.") } }

    /**
     * Copia el respaldo ya comprobado al destino. Lanza si no se pudo escribir entero o si lo releído no coincide.
     * SIN_COMPROBAR: se escribió sin error, pero el proveedor no deja releerlo.
     */
    fun entregar(zipF: File, abrirSalida: () -> OutputStream?, releer: () -> InputStream?): Entrega {
        val fallo = "El respaldo no se completó"
        val md = MessageDigest.getInstance("SHA-256")
        try {
            val salida = abrirSalida() ?: throw BackupException("destino", "$fallo: no pude abrir el destino.")
            salida.use { o ->
                zipF.inputStream().use { ins -> val b = ByteArray(64 * 1024); while (true) { val r = ins.read(b); if (r < 0) break; o.write(b, 0, r); md.update(b, 0, r) } }
                o.flush()
            }
        } catch (e: BackupException) { throw e }
        catch (e: Exception) { throw BackupException("destino", "$fallo (${e.message}). El archivo de destino puede haber quedado incompleto: no lo uses.") }
        val esperado = AtomicFiles.hex(md.digest()); val largo = zipF.length()
        val leido = MessageDigest.getInstance("SHA-256"); var n = 0L
        try {
            val entrada = releer() ?: return Entrega.SIN_COMPROBAR
            entrada.use { ins -> val b = ByteArray(64 * 1024); while (n <= largo) { val r = ins.read(b); if (r < 0) break; leido.update(b, 0, r); n += r } }
        } catch (e: Exception) { return Entrega.SIN_COMPROBAR }
        if (n != largo || AtomicFiles.hex(leido.digest()) != esperado)
            throw BackupException("destino", "$fallo: lo que quedó en el destino no coincide con lo que escribí. No uses ese archivo.")
        return Entrega.CONFIRMADA
    }
}

/**
 * Las revisiones pendientes viajan como «playlists/_pendientes.json»: una versión anterior de la app lo copia como un
 * archivo que no muestra y lo ignora. Nunca viajan diarios, staging ni copias de emergencia.
 */
object PendientesRespaldo {
    const val ARCHIVO = "_pendientes.json"
    const val RUTA = "playlists/$ARCHIVO"

    /**
     * Lo propuesto en otro momento (u otro teléfono) no se puede dar por vigente: queda como historia y hay que buscar de
     * nuevo para revalidarlo. Un cambio pedido y no guardado tampoco se aplica solo.
     */
    fun sinVigencia(p: Pendiente): Pendiente =
        if (p.candidatas.isEmpty() && p.solicitada == null) p
        else p.copy(candidatas = emptyList(), anteriores = (p.candidatas + p.anteriores).distinctBy { it.uri }, solicitada = null,
            veredicto = Veredicto.PERDIDA, nivel = Nivel.DUDOSA,
            motivo = "Viene de un respaldo: busca de nuevo en tu carpeta." +
                (if (p.solicitada != null) " Habías pedido un cambio que no se llegó a guardar." else ""))

    /** Si su lista ya no lo contiene ahí pero hay UNA sola lista con el mismo contenido que se analizó, es esa. */
    private fun ubicar(p: Pendiente, listas: Map<String, List<String>>): Pendiente {
        if (listas[p.lista]?.getOrNull(p.indice) == p.uriOriginal) return p
        val iguales = listas.filter { p.firma != null && ColaFirma.de(it.value) == p.firma && it.value.getOrNull(p.indice) == p.uriOriginal }.keys
        return iguales.singleOrNull()?.let { p.copy(lista = it) } ?: p
    }

    /**
     * [restauradas]: archivos de lista que el respaldo sobrescribió; de lo que había, ahí solo sigue lo que aún describe
     * su posición. Lo del teléfono manda sobre lo del respaldo para la misma entrada.
     */
    fun combinar(vivos: List<Pendiente>, delRespaldo: List<Pendiente>, restauradas: Set<String>, listas: Map<String, List<String>>): List<Pendiente> {
        val quedan = vivos.filter { p -> p.lista !in restauradas || listas[p.lista]?.let { RevisionPendientes.vigente(p, it) } == true }
        val out = LinkedHashMap<String, Pendiente>()
        for (p in quedan) out[PendientesStore.clave(p)] = p
        for (crudo in delRespaldo) {
            val p = sinVigencia(ubicar(crudo, listas))
            val clave = PendientesStore.clave(p)
            val vivo = out[clave]
            out[clave] = if (vivo == null) p else vivo.copy(
                referencia = vivo.referencia ?: p.referencia,
                anteriores = (vivo.anteriores + p.anteriores).distinctBy { it.uri }.filter { a -> vivo.candidatas.none { it.uri == a.uri } })
        }
        return out.values.toList()
    }
}
