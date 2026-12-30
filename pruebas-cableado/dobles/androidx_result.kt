package androidx.activity.result

class ActivityResultLauncher<I> {
    lateinit var entregar: (Any?) -> Unit
    val lanzados = ArrayList<I>()
    fun launch(i: I) { lanzados.add(i) }
}
