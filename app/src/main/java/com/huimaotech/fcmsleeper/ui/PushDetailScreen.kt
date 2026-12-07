package com.huimaotech.fcmsleeper.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huimaotech.fcmsleeper.data.AppCatalogCache
import com.huimaotech.fcmsleeper.data.VendorPushClassifier
import com.huimaotech.fcmsleeper.data.VendorPushComponentCache
import com.huimaotech.fcmsleeper.data.VendorPushResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PushDetailScreen(packageName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val app = remember(packageName) { AppCatalogCache.current().firstOrNull { it.packageName == packageName } }
    val label = app?.label ?: packageName
    val supported = app?.fcmSupported == true
    val registered = app?.fcmRegistered == true
    var vendors by remember(packageName) { mutableStateOf(VendorPushComponentCache.get(packageName)) }
    var scanning by remember(packageName) { mutableStateOf(vendors == null) }

    LaunchedEffect(packageName) {
        if (vendors == null) {
            vendors = withContext(Dispatchers.IO) { detectVendors(context, packageName) }
            scanning = false
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { DetailTopBar("应用详情", onBack) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        ) {
            HeroCard(label, packageName, { AppIcon(packageName, 64.dp) }, trailing = {
                IconButton({ clipboard.setText(androidx.compose.ui.text.AnnotatedString(packageName)); Toast.makeText(context, "已复制包名", Toast.LENGTH_SHORT).show() }) {
                    Icon(Icons.Default.ContentCopy, "复制包名")
                }
            })

            Spacer(Modifier.height(12.dp))
            FcmStatusCard(supported, registered, scanning)

            SectionHeader("快捷操作")
            SegmentedList(
                listOf(
                    SegmentSpec("电池设置", "允许后台推送稳定到达", Icons.Default.BatteryFull, onClick = {
                        open(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
                    }),
                    SegmentSpec("应用商店", "在商店中打开此应用", Icons.Default.Star, onClick = {
                        openOrFallback(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")), Uri.parse("https://play.google.com/store/apps/details?id=$packageName"))
                    }),
                    SegmentSpec("系统应用设置", "权限、通知、存储与网络", Icons.Default.Settings, onClick = {
                        open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }),
                ),
            )

            SectionHeader("厂商推送支持", if (scanning) "正在扫描组件…" else "静态扫描清单组件，不代表推送在线或已注册")
            val results = vendors
            if (results == null) {
                SegmentedList(listOf("Huawei Push", "MiPush", "OPPO Push", "vivo Push", "Honor Push", "Meizu Push").map { name ->
                    SegmentSpec(name, trailing = { SkeletonPill() })
                })
            } else {
                SegmentedList(results.map { r ->
                    SegmentSpec(r.vendor.title, trailing = { StatusPill(r.detected, if (r.detected) "支持" else "不支持") })
                })
            }
        }
    }
}

@Composable
private fun SkeletonPill() {
    Box(Modifier.width(64.dp).height(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
}

@Composable
private fun FcmStatusCard(supported: Boolean, registered: Boolean, scanning: Boolean) {
    val container = if (supported) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
    val onContainer = if (supported) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
    Surface(shape = RoundedCornerShape(24.dp), color = container, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (supported) Icons.Default.CloudDone else Icons.Default.CloudOff, null, Modifier.size(24.dp), tint = onContainer)
                Spacer(Modifier.width(10.dp))
                Text("FCM 推送", style = MaterialTheme.typography.titleMedium, color = onContainer, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Surface(shape = CircleShape, color = onContainer.copy(alpha = 0.14f)) {
                    Text(if (supported) "支持" else "不支持", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = onContainer)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                when {
                    scanning -> "正在检测推送组件…"
                    supported && registered -> "检测到 FCM 组件，且已注册到 Google Play 服务。"
                    supported -> "检测到 FCM 组件，可接收基于 Google Play 服务的推送。"
                    else -> "未在该应用中检测到 Google FCM 推送组件。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = onContainer,
            )
        }
    }
}

private fun detectVendors(context: Context, packageName: String): List<VendorPushResult> {
    val names = try {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of((PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS).toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS)
        }
        buildList {
            info.services?.forEach { add(it.name) }
            info.receivers?.forEach { add(it.name) }
            info.providers?.forEach { add(it.name) }
        }
    } catch (_: Throwable) {
        emptyList()
    }
    return VendorPushClassifier.classify(names.asSequence()).also { VendorPushComponentCache.put(packageName, it) }
}

private fun open(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(context, "系统页面不可用", Toast.LENGTH_SHORT).show() }
}

private fun openOrFallback(context: Context, primary: Intent, fallbackUri: Uri) {
    runCatching { context.startActivity(primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { open(context, Intent(Intent.ACTION_VIEW, fallbackUri)) }
}
