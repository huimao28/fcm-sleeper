package com.huimaotech.fcmsleeper.data

enum class VendorPush(val title: String, val markers: List<String>) {
    HUAWEI("Huawei Push", listOf("huawei", "hms", "pushagent")),
    XIAOMI("MiPush", listOf("mipush", "xiaomi.push")),
    OPPO("OPPO Push", listOf("heytap", "coloros", "oppo.push")),
    VIVO("vivo Push", listOf("vivo.push")),
    HONOR("Honor Push", listOf("honor.push")),
    MEIZU("Meizu Push", listOf("meizu.cloud.push", "mzpush"));
}

data class VendorPushResult(val vendor: VendorPush, val detected: Boolean)

object VendorPushComponentCache {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, List<VendorPushResult>>()
    fun get(packageName: String): List<VendorPushResult>? = cache[packageName]
    fun put(packageName: String, result: List<VendorPushResult>) { cache[packageName] = result }
}

object VendorPushClassifier {
    fun classify(componentNames: Sequence<String>): List<VendorPushResult> {
        val names = componentNames.map(String::lowercase).toList()
        return VendorPush.entries.map { vendor ->
            VendorPushResult(vendor, names.any { name -> vendor.markers.any(name::contains) })
        }
    }
}
