package androidx.activity.result.contract

import android.net.Uri

open class ActivityResultContract<I, O>
object ActivityResultContracts {
    class OpenDocumentTree : ActivityResultContract<Uri?, Uri?>()
    class CreateDocument(mime: String) : ActivityResultContract<String, Uri?>()
}
