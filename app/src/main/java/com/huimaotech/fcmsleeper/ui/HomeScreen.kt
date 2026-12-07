package com.huimaotech.fcmsleeper.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.huimaotech.fcmsleeper.data.AppCatalogCache
import com.huimaotech.fcmsleeper.data.AppRepository
import com.huimaotech.fcmsleeper.data.FcmDiscovery
import com.huimaotech.fcmsleeper.data.ManagedApp
import com.huimaotech.fcmsleeper.data.ShizukuShell
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(onOpenApp: (ManagedApp) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { AppRepository(context) }
    var apps by remember { mutableStateOf(AppCatalogCache.current()) }
    var loading by remember { mutableStateOf(apps.isEmpty()) }
    var query by remember { mutableStateOf("") }
    var chinaOnly by remember { mutableStateOf(false) }
    var showSystem by remember { mutableStateOf(false) }
    var showNonFcm by remember { mutableStateOf(false) }

    fun reload() = scope.launch {
        loading = true
        val discovery = runCatching {
            val shell = ShizukuShell()
            if (shell.authorized()) shell.queryFcmPackages().getOrDefault(FcmDiscovery(emptySet(), emptySet())) else FcmDiscovery(emptySet(), emptySet())
        }.getOrDefault(FcmDiscovery(emptySet(), emptySet()))
        runCatching { repository.load(discovery, true) }
            .onSuccess { apps = it.apps; it.error?.let { error -> Toast.makeText(context, error, Toast.LENGTH_LONG).show() } }
            .onFailure { Toast.makeText(context, "刷新失败：${it.message}", Toast.LENGTH_LONG).show() }
        loading = false
    }

    LaunchedEffect(Unit) { if (apps.isEmpty()) reload() }

    val shown = remember(apps, query, chinaOnly, showSystem, showNonFcm) {
        apps.filter { app ->
            (showSystem || !app.isSystem) &&
                (showNonFcm || app.fcmSupported) &&
                (!chinaOnly || app.isLikelyChinese) &&
                (query.isBlank() || app.label.contains(query, true) || app.packageName.contains(query, true))
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("FCM 休眠管理器", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (loading) "正在扫描…" else "${shown.size} 个应用",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { reload() }, enabled = !loading) {
                Icon(Icons.Default.Refresh, contentDescription = "刷新应用列表")
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("搜索名称或包名") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Clear, "清除") } },
            shape = RoundedCornerShape(20.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { FilterChip(chinaOnly, { chinaOnly = !chinaOnly }, { Text("仅中国 App") }) }
            item { FilterChip(showSystem, { showSystem = !showSystem }, { Text("系统 App") }) }
            item { FilterChip(showNonFcm, { showNonFcm = !showNonFcm }, { Text("非 FCM App") }) }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (loading && apps.isEmpty()) {
                items(8) { SkeletonRow() }
            } else if (shown.isEmpty()) {
                item { EmptyState(Icons.Default.CloudOff, "没有匹配的应用", "调整搜索或筛选条件后再试") }
            } else {
                items(shown, key = { it.packageName }, contentType = { "app" }) { app ->
                    AppRow(app) { onOpenApp(app) }
                }
            }
        }
    }
}

@Composable
private fun AppRow(app: ManagedApp, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app.packageName, 48.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                if (app.fcmSupported) Icons.Default.CloudDone else Icons.Default.CloudOff,
                contentDescription = if (app.fcmSupported) "支持 FCM" else "未检测到 FCM",
                tint = if (app.fcmSupported) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
