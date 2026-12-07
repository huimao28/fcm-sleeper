package com.huimaotech.fcmsleeper.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.huimaotech.fcmsleeper.policy.PackageRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ManagedApp(
    val packageName: String,
    val label: String,
    val selected: Boolean,
    val delayMinutes: Int,
    val fcmSupported: Boolean,
    val fcmRegistered: Boolean,
    val isLikelyChinese: Boolean,
    val isSystem: Boolean,
    val classificationReason: String? = null
)

data class AppLoadResult(val apps: List<ManagedApp>, val error: String? = null)

class AppRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("managed_apps", Context.MODE_PRIVATE)
    private val pm = context.packageManager

    fun selectedPackages(): Set<String> = prefs.getStringSet("selected", emptySet())?.toSet().orEmpty()
    fun delay(pkg: String) = prefs.getInt("delay:$pkg", 5).takeIf { it in setOf(1, 5, 10, 30) } ?: 5
    fun setSelected(pkg: String, value: Boolean) {
        val selected = selectedPackages().toMutableSet().apply { if (value) add(pkg) else remove(pkg) }
        prefs.edit().putStringSet("selected", selected).apply()
    }
    fun setDelay(pkg: String, value: Int) {
        require(value in setOf(1, 5, 10, 30))
        prefs.edit().putInt("delay:$pkg", value).apply()
    }

    /**
     * Keep this query identical to FCMPushViewer's baseline. Combining service metadata here can
     * make PackageManager return a transaction too large on devices with hundreds of applications.
     */
    suspend fun load(discovery: FcmDiscovery = FcmDiscovery(emptySet(), emptySet()), force: Boolean = false): AppLoadResult =
        AppCatalogCache.load(force) { scan(discovery) }

    private suspend fun scan(discovery: FcmDiscovery): AppLoadResult =
        withContext(Dispatchers.IO) {
            try {
                val flags = PackageManager.GET_RECEIVERS
                val packages = if (Build.VERSION.SDK_INT >= 33) {
                    pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getInstalledPackages(flags)
                }
                val selected = selectedPackages()
                val apps = packages.mapNotNull { info ->
                    runCatching {
                        val appInfo = info.applicationInfo ?: return@runCatching null
                        val pkg = info.packageName
                        if (!PackageRules.isValid(pkg) || PackageRules.isHardExcluded(pkg, context.packageName)) return@runCatching null

                        // FCMPushViewer ff311bd2 baseline: exact receiver names only.
                        val receiverNames = info.receivers.orEmpty().asSequence().map { it.name }
                        val baselineFcm = FcmReceiverBaseline.supports(receiverNames)
                        // Modern MESSAGING_EVENT services arrive only as compact package names from
                        // Shizuku UserService; never request all services through PackageManager.
                        val supported = baselineFcm || pkg in discovery.supported
                        val classification = ChinaAppClassifier.classify(
                            packageName = pkg,
                            componentNames = info.receivers.orEmpty().asSequence().map { it.name }
                        )
                        ManagedApp(
                            pkg,
                            appInfo.loadLabel(pm).toString(),
                            pkg in selected,
                            delay(pkg),
                            supported,
                            pkg in discovery.registered,
                            classification.isLikelyChinese,
                            (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                            classification.reason
                        )
                    }.getOrNull()
                }.filterNotNull().sortedBy { it.label.lowercase() }
                AppLoadResult(apps)
            } catch (error: Throwable) {
                AppLoadResult(emptyList(), "读取已安装应用失败：${error.message ?: error.javaClass.simpleName}")
            }
        }
}

class EventLog(context: Context) {
    private val prefs = context.getSharedPreferences("event_log", 0)
    fun add(message: String) {
        prefs.edit().putString("rows", (listOf("${System.currentTimeMillis()}|$message") + rows()).take(100).joinToString("\n")).apply()
    }
    fun rows() = prefs.getString("rows", "").orEmpty().lines().filter(String::isNotBlank)
}
