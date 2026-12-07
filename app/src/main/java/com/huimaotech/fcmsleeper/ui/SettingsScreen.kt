package com.huimaotech.fcmsleeper.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.huimaotech.fcmsleeper.data.EventLog
import com.huimaotech.fcmsleeper.data.ShizukuShell
import com.huimaotech.fcmsleeper.data.UsageAccessChecker

@Composable
fun SettingsScreen(onRequestNotification: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val shell = remember { ShizukuShell() }
    var tick by remember { mutableIntStateOf(0) }
    var showLog by remember { mutableStateOf(false) }

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { tick += 1 }
    }

    val shizukuAuthorized = remember(tick) { runCatching { shell.authorized() }.getOrDefault(false) }
    val shizukuAvailable = remember(tick) { runCatching { shell.available() }.getOrDefault(false) }
    val usageAllowed = remember(tick) { UsageAccessChecker.isAllowed(context) }
    val notificationAllowed = remember(tick) {
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)) {
            Text("设置", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }

        Column(Modifier.padding(horizontal = 16.dp)) {
            SectionHeader("权限与执行")
            SegmentedList(listOf(
                SegmentSpec(
                    title = "Shizuku",
                    description = when {
                        shizukuAuthorized -> "已授权，可执行 am kill"
                        shizukuAvailable -> "已运行，等待授权"
                        else -> "未运行，请先启动 Shizuku"
                    },
                    icon = Icons.Default.VerifiedUser,
                    onClick = {
                        if (runCatching { shell.available() }.getOrDefault(false)) {
                            shell.requestPermission()
                        } else {
                            context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let { intent ->
                                runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    .onFailure { Toast.makeText(context, "未找到 Shizuku", Toast.LENGTH_LONG).show() }
                            } ?: Toast.makeText(context, "未找到 Shizuku", Toast.LENGTH_LONG).show()
                        }
                    },
                    trailing = { StatusPill(shizukuAuthorized, if (shizukuAuthorized) "已授权" else "未授权") },
                ),
                SegmentSpec(
                    title = "使用情况访问",
                    description = if (usageAllowed) "可读取前台切换，策略可运行" else "缺少此权限时无法判断离开前台",
                    icon = Icons.Default.DataUsage,
                    onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } },
                    trailing = { StatusPill(usageAllowed, if (usageAllowed) "已授权" else "未授权") },
                ),
                SegmentSpec(
                    title = "通知权限",
                    description = if (notificationAllowed) "前台服务通知可见" else "策略仍运行，但前台通知不可见",
                    icon = Icons.Default.Notifications,
                    onClick = { if (Build.VERSION.SDK_INT >= 33) onRequestNotification() },
                    trailing = { StatusPill(notificationAllowed, if (notificationAllowed) "已授权" else "未授权") },
                ),
            ))

            SectionHeader("诊断")
            SegmentedList(listOf(
                SegmentSpec("事件日志", "最近的休眠、唤醒与执行记录", Icons.Default.History, onClick = { showLog = true }),
                SegmentSpec("GMS FCM 诊断", "打开 Google Play 服务的推送诊断页面", Icons.Default.Info, onClick = {
                    val intent = Intent().setComponent(ComponentName("com.google.android.gms", "com.google.android.gms.gcm.GcmDiagnostics"))
                    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { Toast.makeText(context, "此设备的 GMS 诊断页不可用", Toast.LENGTH_LONG).show() }
                }),
            ))

            SectionHeader("关于")
            SegmentedList(listOf(
                SegmentSpec("安全说明", "仅执行固定命令 am kill PACKAGE，从不 force-stop，并跳过本应用、GMS 与当前前台应用。", Icons.Default.VerifiedUser),
                SegmentSpec("版本", "FCM 休眠管理器 0.9.0 (18)", Icons.Default.Android),
            ))
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showLog) {
        val rows = remember { EventLog(context).rows().take(30) }
        AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("事件日志") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (rows.isEmpty()) Text("暂无事件", style = MaterialTheme.typography.bodyMedium)
                    else rows.forEach { row ->
                        val parts = row.split("|", limit = 2)
                        Text(
                            (parts.getOrNull(1) ?: row),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton({ showLog = false }) { Text("关闭") } },
        )
    }
}
