// SUSTITUTOS de Media3 para ejecutar EqProcessor en una JVM. Reproducen el contrato de BaseAudioProcessor que usa la app:
// configure() deja el formato PENDIENTE y flush() lo activa. No son Media3.
package androidx.media3.common

object C { const val ENCODING_PCM_16BIT = 2; const val ENCODING_PCM_FLOAT = 4 }
class Metadata { fun length() = 0; fun get(i: Int): Any = error("sin etiquetas") }
