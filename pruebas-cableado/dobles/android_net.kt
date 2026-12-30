package android.net

class Uri private constructor(private val s: String) {
    override fun toString() = s
    val lastPathSegment: String? get() = s.substringAfterLast('/')
    companion object { fun parse(s: String) = Uri(s) }
}
