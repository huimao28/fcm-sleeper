package com.huimaotech.fcmsleeper.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.huimaotech.fcmsleeper.data.AppCatalogCache
import com.huimaotech.fcmsleeper.data.CompactProcessState
import com.huimaotech.fcmsleeper.data.MonitorRuntimeStore
import com.huimaotech.fcmsleeper.data.MonitorState
import com.huimaotech.fcmsleeper.data.MonitorStateMapper
import com.huimaotech.fcmsleeper.data.PolicyGroupRepository
import com.huimaotech.fcmsleeper.data.ShizukuShell
import com.huimaotech.fcmsleeper.policy.PolicyGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class ManagedRef(val packageName: String, val group: PolicyGroup)

@Composable
fun MonitorScreen(onOpenApp: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val repository = remember { PolicyGroupRepository(context) }
    val shell = remember { ShizukuShell() }
    var managed by remember { mutableStateOf<List<ManagedRef>>(emptyList()) }
    var states by remember { mutableStateOf<Map<String, CompactProcessState>>(emptyMap()) }
    var shizukuAvailable by remember { mutableStateOf(true) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val runtimeRevision by MonitorRuntimeStore.revision.collectAsState()

    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val current = repository.groups().filter { it.enabled }
                    .flatMap { group -> group.packages.map { ManagedRef(it, group) } }
                    .distinctBy { it.packageName }
                managed = current
                now = System.currentTimeMillis()
                val available = withContext(Dispatchers.IO) { runCatching { shell.authorized() }.getOrDefault(false) }
                shizukuAvailable = available
                states = if (available && current.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        shell.queryPackageStates(current.map { it.packageName }.toSet()).getOrDefault(emptyMap())
                    }
                } else emptyMap()
                var elapsed = 0
                while (elapsed < 15_000) {
                    delay(1_000); elapsed += 1_000
                    now = System.currentTimeMillis()
                }
            }
        }
    }

    // Service publications and a successful manual kill bypass the 15-second poll.
    LaunchedEffect(runtimeRevision, managed) {
        if (managed.isEmpty()) return@LaunchedEffect
        val available = withContext(Dispatchers.IO) { runCatching { shell.authorized() }.getOrDefault(false) }
        shizukuAvailable = available
        val queriedPackages = managed.map { it.packageName }.toSet()
        states = if (available) withContext(Dispatchers.IO) {
            shell.queryPackageStates(queriedPackages).getOrDefault(emptyMap())
        } else emptyMap()
        if (available) MonitorRuntimeStore.processQueryCompleted(queriedPackages)
    }

    val labels = remember { AppCatalogCache.current().associate { it.packageName to it.label } }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)) {
            Text("监控", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(
                if (managed.isEmpty()) "还没有受管应用" else "${managed.size} 个受管应用 · 15 秒同步状态",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (managed.isEmpty()) {
            EmptyState(Icons.Default.Timeline, "暂无受管应用", "在策略组中添加应用后，这里会显示实时后台状态与休眠倒计时。")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(managed, key = { it.packageName }, contentType = { "monitor" }) { ref ->
                    val pending = MonitorRuntimeStore.pending(ref.packageName)
                    val foreground = MonitorRuntimeStore.foregroundPackage == ref.packageName
                    val state = MonitorStateMapper.map(
                        isForeground = foreground,
                        pendingDueAt = pending?.dueAt,
                        process = states[ref.packageName].takeUnless { MonitorRuntimeStore.isForcedSleeping(ref.packageName) },
                        shizukuAvailable = shizukuAvailable,
                    )
                    MonitorRowCard(
                        packageName = ref.packageName,
                        label = labels[ref.packageName] ?: ref.packageName,
                        group = ref.group,
                        state = state,
                        dueAt = pending?.dueAt,
                        now = now,
                        onClick = { onOpenApp(ref.packageName) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MonitorRowCard(
    packageName: String,
    label: String,
    group: PolicyGroup,
    state: MonitorState,
    dueAt: Long?,
    now: Long,
    onClick: () -> Unit,
) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(packageName, 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                Text(stateLabel(state), style = MaterialTheme.typography.bodyMedium, color = stateColor(state))
                Text("${group.name} · 延时 ${group.delayMinutes} 分钟", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            if (state == MonitorState.PENDING && dueAt != null) {
                Spacer(Modifier.width(10.dp))
                Box(contentAlignment = Alignment.Center) {
                    val remaining = (dueAt - now).coerceAtLeast(0L)
                    val total = (group.delayMinutes * 60_000L).coerceAtLeast(1L)
                    CircularProgressIndicator(
                        progress = { (remaining.toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.size(46.dp),
                        strokeWidth = 4.dp,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                    Text(MonitorStateMapper.remainingText(dueAt, now), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun stateColor(state: MonitorState) = when (state) {
    MonitorState.FOREGROUND -> MaterialTheme.colorScheme.primary
    MonitorState.PENDING -> MaterialTheme.colorScheme.tertiary
    MonitorState.STOPPED_ERROR, MonitorState.SHIZUKU_UNAVAILABLE -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun stateLabel(state: MonitorState) = when (state) {
    MonitorState.FOREGROUND -> "前台运行"
    MonitorState.PENDING -> "后台等待休眠"
    MonitorState.RUNNING -> "后台进程运行"
    MonitorState.SLEEPING -> "无进程 / 已休眠"
    MonitorState.STOPPED_ERROR -> "stopped=true，FCM 无法唤醒"
    MonitorState.SHIZUKU_UNAVAILABLE -> "Shizuku 不可用"
}
