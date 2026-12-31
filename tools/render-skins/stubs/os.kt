package android.system
object Os { fun rename(a: String, b: String) { java.io.File(a).renameTo(java.io.File(b)) } }
