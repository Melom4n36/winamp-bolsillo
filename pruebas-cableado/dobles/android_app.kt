package android.app

import android.content.Context

typealias Accion = (Any?, Int) -> Unit

class AlertDialog(val titulo: String, val mensaje: String, val botones: Map<String, Accion?>, val alCancelar: ((Any?) -> Unit)?) {
    fun pulsar(boton: String) { check(boton in botones) { "no existe el botón $boton" }; botones[boton]?.invoke(this, 0) }
    fun atras() { alCancelar?.invoke(this) }

    class Builder(private val c: Context) {
        private var t = ""
        private var m = ""
        private val b = LinkedHashMap<String, Accion?>()
        private var x: ((Any?) -> Unit)? = null
        fun setTitle(v: CharSequence) = apply { t = v.toString() }
        fun setMessage(v: CharSequence?) = apply { m = v?.toString() ?: "" }
        fun setPositiveButton(v: CharSequence, l: Accion?) = apply { b[v.toString()] = l }
        fun setNegativeButton(v: CharSequence, l: Accion?) = apply { b[v.toString()] = l }
        fun setNeutralButton(v: CharSequence, l: Accion?) = apply { b[v.toString()] = l }
        fun setOnCancelListener(l: (Any?) -> Unit) = apply { x = l }
        fun show(): AlertDialog = AlertDialog(t, m, b, x).also { c.dialogos.add(it) }
    }
}
