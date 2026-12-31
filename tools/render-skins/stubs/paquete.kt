package android.content.pm
class PackageInfo(val version: Long = 1)
class PackageManager { fun getPackageInfo(n: String, f: Int) = PackageInfo() }
