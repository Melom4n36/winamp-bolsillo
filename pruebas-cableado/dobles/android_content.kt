package android.content

import android.app.AlertDialog
import android.net.Uri
import java.io.File
import java.io.OutputStream

open class Context {
    lateinit var cacheDir: File
    lateinit var filesDir: File
    lateinit var contentResolver: ContentResolver
    lateinit var avisos: MutableList<String>
    val dialogos = ArrayList<AlertDialog>()
    val applicationContext: Context get() = this
}

class ContentResolver(private val abrir: (Uri, String) -> OutputStream?) {
    fun openOutputStream(u: Uri, modo: String): OutputStream? = abrir(u, modo)
}

class ActivityNotFoundException : RuntimeException()
