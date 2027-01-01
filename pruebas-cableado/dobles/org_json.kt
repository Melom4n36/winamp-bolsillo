// SUSTITUTO solo para las pruebas JVM: lo justo de org.json que usa la cola (en android.jar los métodos están vacíos).
package org.json

import mx.isma.winampbolsillo.MiniJson

class JSONObject {
    private val m = LinkedHashMap<String, Any?>()
    constructor()
    constructor(texto: String) { m.putAll(MiniJson.obj(texto)) }
    fun put(k: String, v: Any?): JSONObject { m[k] = v; return this }
    fun put(k: String, v: Int): JSONObject { m[k] = v.toLong(); return this }
    fun put(k: String, v: Long): JSONObject { m[k] = v; return this }
    fun optString(k: String): String = m[k] as? String ?: ""
    fun optInt(k: String, si: Int): Int = (m[k] as? Number)?.toInt() ?: si
    fun optLong(k: String, si: Long): Long = (m[k] as? Number)?.toLong() ?: si
    override fun toString(): String = MiniJson.write(m)
}
