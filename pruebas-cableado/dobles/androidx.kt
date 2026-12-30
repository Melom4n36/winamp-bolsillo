package androidx.activity

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract

open class ComponentActivity : Context() {
    var isFinishing = false
    var isDestroyed = false
    /** En el orden de registro, igual que identifica Android los selectores al recrear la pantalla. */
    val selectores = ArrayList<ActivityResultLauncher<*>>()
    fun <I, O> registerForActivityResult(c: ActivityResultContract<I, O>, cb: (O) -> Unit): ActivityResultLauncher<I> =
        ActivityResultLauncher<I>().also { l ->
            @Suppress("UNCHECKED_CAST")
            l.entregar = { r -> cb(r as O) }
            selectores.add(l)
        }
    fun runOnUiThread(f: () -> Unit) = f()
}
