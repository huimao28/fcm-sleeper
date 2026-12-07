package com.huimaotech.fcmsleeper.data

/**
 * 基于 FlClash 的公开 ChinaPackageMatcher/PackageResolver 机制重写。
 * Upstream: https://github.com/chen08209/FlClash, commit
 * deba70d80d2af509171f9c6465de9d14719f0399 (GPL-3.0).
 * 归属与差异详见项目 NOTICE。结果是启发式“推断”，并非国别事实。
 */
object ChinaAppClassifier {
    data class Classification(val isLikelyChinese: Boolean, val reason: String? = null)

    private val skippedRoots = listOf(
        "com.google", "com.android.chrome", "com.android.vending", "com.microsoft",
        "com.apple", "com.zhiliaoapp.musically", "com.mxtech", "com.stubhub"
    )

    // 与所注明 FlClash commit 的公开规则集对齐；故意使用宽松前缀，而非点边界。
    internal val knownPrefixes = listOf(
        "com.tencent", "com.alibaba", "com.umeng", "com.qihoo", "com.ali",
        "com.alipay", "com.amap", "com.sina", "com.weibo", "com.vivo",
        "com.xiaomi", "com.huawei", "com.taobao", "com.secneo", "s.h.e.l.l",
        "com.stub", "com.kiwisec", "com.secshell", "com.wrapper", "cn.securitystack",
        "com.mogosec", "com.secoen", "com.netease", "com.mx", "com.qq.e",
        "com.baidu", "com.bytedance", "com.bugly", "com.miui", "com.oppo",
        "com.coloros", "com.iqoo", "com.meizu", "com.gionee", "cn.nubia",
        "com.oplus", "andes.oplus", "com.unionpay", "cn.wps"
    )

    fun isSkipped(packageName: String): Boolean = skippedRoots.any {
        packageName == it || packageName.startsWith("$it.")
    }

    fun matchesKnownPrefix(name: String): Boolean = knownPrefixes.any(name::startsWith)

    fun classify(
        packageName: String,
        componentNames: Sequence<String> = emptySequence(),
        archiveHasKnownPrefix: Boolean = false
    ): Classification {
        if (isSkipped(packageName)) return Classification(false)
        if (matchesKnownPrefix(packageName)) return Classification(true, "包名命中 FlClash 前缀规则")
        if (componentNames.any(::matchesKnownPrefix)) return Classification(true, "组件类名命中 FlClash 前缀规则")
        if (archiveHasKnownPrefix) return Classification(true, "APK DEX 命中 FlClash 前缀规则")
        return Classification(false)
    }
}

enum class AppListScope { ALL, CHINA_ONLY }

object AppListFilter {
    fun matches(label: String, packageName: String, isLikelyChinese: Boolean, query: String, scope: AppListScope): Boolean {
        val needle = query.trim()
        val searchMatch = needle.isEmpty() || label.contains(needle, ignoreCase = true) || packageName.contains(needle, ignoreCase = true)
        return searchMatch && (scope == AppListScope.ALL || isLikelyChinese)
    }
}
