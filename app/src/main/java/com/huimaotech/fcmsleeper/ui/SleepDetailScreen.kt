package com.huimaotech.fcmsleeper.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.huimaotech.fcmsleeper.data.AppCatalogCache
import com.huimaotech.fcmsleeper.data.EventLog
import com.huimaotech.fcmsleeper.data.MonitorRuntimeStore
import com.huimaotech.fcmsleeper.data.PolicyGroupRepository
import com.huimaotech.fcmsleeper.data.ShizukuShell
import com.huimaotech.fcmsleeper.data.SafeKillExecutor
import com.huimaotech.fcmsleeper.service.SleepMonitorStarter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepDetailScreen(packageName: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { PolicyGroupRepository(context) }
    val shell = remember { ShizukuShell() }
    val killer = remember { SafeKillExecutor(context.packageName, shell) }
    val runtimeRevision by MonitorRuntimeStore.revision.collectAsState()
    val scope = rememberCoroutineScope()
    val label = remember(packageName) { AppCatalogCache.current().firstOrNull { it.packageName == packageName }?.label ?: packageName }
    val group = remember(packageName) { repository.groupForPackage(packageName) }
    var enabled by remember(packageName) { mutableStateOf(group != null) }
    var delay by remember(packageName) { mutableIntStateOf(group?.delayMinutes ?: 5) }
    var shizukuOk by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(packageName) { shizukuOk = runCatching { shell.authorized() }.getOrDefault(false) }

    fun applyChange(newEnabled: Boolean, newDelay: Int) {
        enabled = newEnabled
        delay = newDelay
        if (newEnabled) {
            repository.setAppEnabled(packageName, true)
            repository.setAppDelay(packageName, newDelay)
        } else {
            repository.setAppEnabled(packageName, false)
        }
        SleepMonitorStarter.sync(context)
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.surface, topBar = { DetailTopBar("休眠管理", onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            HeroCard(label, packageName, { AppIcon(packageName, 64.dp) })
            Spacer(Modifier.height(12.dp))

            SectionHeader("当前状态")
            runtimeRevision // observe service/manual state publications
            val pending = MonitorRuntimeStore.pending(packageName)
            SegmentedList(listOf(
                SegmentSpec(
                    title = when {
                        MonitorRuntimeStore.foregroundPackage == packageName -> "前台运行"
                        pending != null -> "后台等待休眠"
                        else -> "未在计时"
                    },
                    description = pending?.let { "剩余 ${com.huimaotech.fcmsleeper.data.MonitorStateMapper.remainingText(it.dueAt, System.currentTimeMillis())}" }
                        ?: "离开前台后按策略延时执行 am kill",
                    trailing = { StatusPill(pending != null, if (pending != null) "计时中" else "待机") },
                ),
                SegmentSpec("所属策略组", enabled.takeIf { it }?.let { "由策略组管理 · 延时 $delay 分钟" } ?: "尚未加入任何策略组"),
            ))

            SectionHeader("自动休眠")
            SegmentedList(listOf(
                SegmentSpec(
                    title = "离开应用后自动休眠",
                    description = "只执行 am kill，不影响 FCM 唤醒",
                    trailing = { Switch(enabled, { applyChange(it, delay) }) },
                ),
            ))

            SectionHeader("延时")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(1, 5, 10, 30).forEachIndexed { index, minutes ->
                    SegmentedButton(
                        selected = delay == minutes,
                        onClick = { applyChange(true, minutes) },
                        shape = SegmentedButtonDefaults.itemShape(index, 4),
                    ) { Text("$minutes 分") }
                }
            }

            SectionHeader("操作")
            SegmentedList(listOf(
                SegmentSpec(
                    title = "立即结束后台",
                    description = "固定执行 am kill，绝不 force-stop",
                    icon = Icons.Default.Bolt,
                    onClick = {
                        if (busy) return@SegmentSpec
                        scope.launch {
                            busy = true
                            when {
                                !shell.available() -> Toast.makeText(context, "Shizuku 未运行", Toast.LENGTH_LONG).show()
                                !shell.authorized() -> { shell.requestPermission(); Toast.makeText(context, "请在 Shizuku 中允许授权", Toast.LENGTH_LONG).show() }
                                else -> {
                                    val result = killer.execute(packageName, MonitorRuntimeStore.foregroundPackage)
                                    if (result.success) MonitorRuntimeStore.markKilled(packageName)
                                    EventLog(context).add("$packageName 手动 am kill：${result.reason}")
                                    Toast.makeText(context, if (result.success) "已结束后台（stopped=false，仍可被 FCM 唤醒）" else "未执行：${result.reason}", Toast.LENGTH_LONG).show()
                                }
                            }
                            busy = false
                        }
                    },
                ),
                SegmentSpec("电池设置", "允许后台推送稳定到达", Icons.Default.BatteryFull, onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                }),
                SegmentSpec("系统应用设置", "权限、通知、存储与网络", Icons.Default.Settings, onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }),
            ))

            SectionHeader("执行权限")
            SegmentedList(listOf(
                SegmentSpec(
                    title = if (shizukuOk) "Shizuku 已连接" else if (runCatching { shell.available() }.getOrDefault(false)) "Shizuku 等待授权" else "Shizuku 未运行",
                    description = "仅用于读取状态和执行 am kill",
                    trailing = { StatusPill(shizukuOk, if (shizukuOk) "可用" else "不可用") },
                ),
            ))
        }
    }
}
