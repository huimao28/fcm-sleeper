package com.huimaotech.fcmsleeper.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Rule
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
import com.huimaotech.fcmsleeper.data.ManagedApp
import com.huimaotech.fcmsleeper.data.PolicyGroupRepository
import com.huimaotech.fcmsleeper.policy.PolicyGroup
import com.huimaotech.fcmsleeper.service.SleepMonitorStarter

@Composable
fun GroupsScreen(onEditGroup: (String) -> Unit) {
    val context = LocalContext.current
    val repository = remember { PolicyGroupRepository(context) }
    var groups by remember { mutableStateOf(repository.groups()) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Column(Modifier.padding(start = 4.dp, bottom = 4.dp)) {
                    Text("策略组", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text("每个应用只能属于一个策略组", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (groups.isEmpty()) {
                item { EmptyState(Icons.Default.Rule, "还没有策略组", "创建一个策略组，为支持 FCM 的应用统一设置离开前台后的休眠延时。") }
            } else {
                items(groups, key = { it.id }, contentType = { "group" }) { group ->
                    GroupCard(
                        group = group,
                        onOpen = { onEditGroup(group.id) },
                        onToggle = { enabled ->
                            repository.setEnabled(group.id, enabled)
                            groups = repository.groups()
                            SleepMonitorStarter.sync(context)
                        },
                    )
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { onEditGroup("new") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Icon(Icons.Default.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("新建策略组")
        }
    }
}

@Composable
private fun GroupCard(group: PolicyGroup, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    Surface(onClick = onOpen, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(
                    "延时 ${group.delayMinutes} 分钟 · ${group.packages.size} 个应用",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                StatusPill(group.enabled, if (group.enabled) "已启用" else "已停用")
            }
            Switch(group.enabled, onToggle)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupEditorScreen(groupId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { PolicyGroupRepository(context) }
    val existing = remember(groupId) { if (groupId == "new") null else repository.find(groupId) }
    val isNew = existing == null
    var name by remember { mutableStateOf(existing?.name ?: "新策略组") }
    var enabled by remember { mutableStateOf(existing?.enabled ?: true) }
    var delay by remember { mutableIntStateOf(existing?.delayMinutes ?: 5) }
    var selected by remember { mutableStateOf(existing?.packages ?: emptySet()) }
    var query by remember { mutableStateOf("") }
    var chinaOnly by remember { mutableStateOf(false) }
    var showSystem by remember { mutableStateOf(false) }
    var showNonFcm by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val owners = remember(groupId) { repository.ownerMap(excludingId = existing?.id) }
    val apps: List<ManagedApp> = AppCatalogCache.current()
    val shown = remember(apps, query, chinaOnly, showSystem, showNonFcm) {
        apps.filter { app ->
            (showSystem || !app.isSystem) && (showNonFcm || app.fcmSupported) &&
                (!chinaOnly || app.isLikelyChinese) &&
                (query.isBlank() || app.label.contains(query, true) || app.packageName.contains(query, true))
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { DetailTopBar(if (isNew) "新建策略组" else "编辑策略组", onBack) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!isNew) {
                        OutlinedButton(
                            onClick = { confirmDelete = true },
                            modifier = Modifier.height(52.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Icon(Icons.Default.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("删除") }
                    }
                    Button(
                        onClick = {
                            val target = PolicyGroup(
                                id = existing?.id ?: java.util.UUID.randomUUID().toString(),
                                name = name.trim().ifBlank { "未命名策略组" },
                                delayMinutes = delay,
                                enabled = enabled,
                                packages = selected,
                            )
                            repository.save(target)
                            SleepMonitorStarter.sync(context)
                            onBack()
                        },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                    ) { Text("保存 · ${selected.size} 个应用") }
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("策略组名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("启用策略组", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(enabled, { enabled = it })
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("离开前台后的延时", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(1, 5, 10, 30).forEachIndexed { index, minutes ->
                        SegmentedButton(selected = delay == minutes, onClick = { delay = minutes }, shape = SegmentedButtonDefaults.itemShape(index, 4)) {
                            Text("$minutes 分")
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索名称或包名") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Default.Clear, "清除") } },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                item { FilterChip(chinaOnly, { chinaOnly = !chinaOnly }, { Text("仅中国 App") }) }
                item { FilterChip(showSystem, { showSystem = !showSystem }, { Text("系统 App") }) }
                item { FilterChip(showNonFcm, { showNonFcm = !showNonFcm }, { Text("非 FCM App") }) }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(shown, key = { it.packageName }, contentType = { "picker" }) { app ->
                    val owner = owners[app.packageName]
                    PickerRow(
                        app = app,
                        checked = app.packageName in selected,
                        ownerName = owner?.name,
                        onToggle = { checked ->
                            if (owner == null) selected = if (checked) selected + app.packageName else selected - app.packageName
                        },
                    )
                }
            }
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除策略组？") },
            text = { Text("将删除“${existing.name}”，并取消该组所有待执行的休眠计时。此操作无法撤销。") },
            confirmButton = {
                TextButton({ repository.delete(existing.id); SleepMonitorStarter.sync(context); confirmDelete = false; onBack() }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun PickerRow(app: ManagedApp, checked: Boolean, ownerName: String?, onToggle: (Boolean) -> Unit) {
    val enabled = ownerName == null
    Surface(
        onClick = { onToggle(!checked) },
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app.packageName, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    ownerName?.let { "已属于“$it”" } ?: app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ownerName != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Checkbox(checked = checked, onCheckedChange = if (enabled) onToggle else null, enabled = enabled)
        }
    }
}
