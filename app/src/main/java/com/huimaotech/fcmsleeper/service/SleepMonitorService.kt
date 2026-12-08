package com.huimaotech.fcmsleeper.service

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.huimaotech.fcmsleeper.MainActivity
import com.huimaotech.fcmsleeper.data.*
import com.huimaotech.fcmsleeper.policy.*
import kotlinx.coroutines.*

class SleepMonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val policy = DelayPolicy()
    private lateinit var groups: PolicyGroupRepository
    private lateinit var log: EventLog
    private val shell = ShizukuShell()
    private val killer by lazy { SafeKillExecutor(packageName, shell) }
    private var foreground: String? = null
    private var loopJob: Job? = null
    private var lastUsageQueryTime = 0L
    private val eventDeduplicator = UsageEventDeduplicator()
    private val bootstrappedPackages = mutableSetOf<String>()
    private var lastReconcileTime = 0L

    override fun onCreate() {
        super.onCreate(); groups = PolicyGroupRepository(this); log = EventLog(this)
        val channel = NotificationChannel(CHANNEL, "休眠策略", NotificationManager.IMPORTANCE_LOW).apply { description = "前台应用变化与延时休眠" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_MONITOR), PendingIntent.FLAG_IMMUTABLE)
        startForeground(7, NotificationCompat.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("FCM 休眠策略运行中").setContentText("按策略组独立计时，仅执行 am kill").setContentIntent(pi).setOngoing(true).build())
        log.add("休眠监控服务已创建")
        startLoopOnce()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        log.add("休眠监控服务启动 startId=$startId")
        startLoopOnce()
        return START_STICKY
    }

    private fun startLoopOnce() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch { loop() }
    }

    private suspend fun loop() {
        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            val active = groups.enabledDelayMap().filterKeys { !PackageRules.isHardExcluded(it, packageName) }
            if (active.isEmpty()) { MonitorRuntimeStore.clear(); log.add("没有启用策略，休眠监控服务停止"); stopSelf(); return }

            val removed = bootstrappedPackages - active.keys
            removed.forEach { if (policy.contains(it)) log.add("$it 策略移除或停用，取消后台计时") }
            bootstrappedPackages.retainAll(active.keys)
            policy.reconcile(active)

            val missing = active.keys - bootstrappedPackages
            if (missing.isNotEmpty()) bootstrap(active, missing, now)
            pollUsageEvents(active, now)
            if (now - lastReconcileTime >= RECONCILE_MS) reconcileRuntime(active, now)

            // Publish before consuming due timers so the monitor can observe restored state.
            MonitorRuntimeStore.publish(foreground, policy.pendingSnapshot())
            policy.due(now).forEach { pkg ->
                log.add("$pkg 后台计时到期，准备执行 am kill")
                val latestActive = groups.enabledDelayMap()
                if (pkg !in latestActive) {
                    log.add("$pkg 到期时策略已失效，取消执行")
                } else {
                    val result = killer.execute(pkg, foreground)
                    if (result.success) MonitorRuntimeStore.markKilled(pkg)
                    log.add("$pkg 到期：${result.reason}")
                }
            }
            MonitorRuntimeStore.publish(foreground, policy.pendingSnapshot())
            delay(POLL_MS)
        }
    }

    private suspend fun bootstrap(active: Map<String, Int>, missing: Set<String>, now: Long) {
        val records = queryUsageEvents(now - HISTORY_MS, now)
        // Prime overlap deduplication even when Shizuku is temporarily unavailable.
        records.forEach(eventDeduplicator::accept)
        lastUsageQueryTime = now
        val states = shell.queryPackageStates(active.keys).getOrElse {
            val rebuilt = UsageStateRebuilder.rebuild(records, active, emptyMap(), now)
            updateForeground(rebuilt.foregroundPackage, active, now, "启动重建")
            log.add("后台计时重建等待 Shizuku：${it.message ?: "进程状态查询失败"}")
            return
        }.mapValues { (_, state) -> ManagedProcessState(state.running, state.stopped) }
        val rebuilt = UsageStateRebuilder.rebuild(records, active, states, now)
        updateForeground(rebuilt.foregroundPackage, active, now, "启动重建")
        missing.forEach { pkg ->
            val restored = rebuilt.pending[pkg]
            if (restored != null && pkg != foreground) {
                policy.restoreBackground(pkg, restored.leftAt, restored.delayMinutes)
                log.add("$pkg 恢复后台计时：leftAt=${restored.leftAt}，延时 ${restored.delayMinutes} 分钟")
            } else if (pkg == foreground) {
                policy.enteredForeground(pkg)
                log.add("$pkg 当前前台，取消后台计时")
            }
        }
        bootstrappedPackages += missing
        log.add("UsageEvents 状态重建完成：受管=${active.size}，新增=${missing.size}，前台=${foreground ?: "未知"}")
    }

    private suspend fun reconcileRuntime(active: Map<String, Int>, now: Long) {
        val records = queryUsageEvents(now - HISTORY_MS, now)
        val states = shell.queryPackageStates(active.keys).getOrElse {
            log.add("定期对账等待 Shizuku：${it.message ?: "进程状态查询失败"}")
            return
        }.mapValues { (_, state) -> ManagedProcessState(state.running, state.stopped) }
        val rebuilt = UsageStateRebuilder.rebuild(records, active, states, now)
        updateForeground(rebuilt.foregroundPackage, active, now, "定期对账")
        active.forEach { (pkg, _) ->
            when {
                pkg == rebuilt.foregroundPackage -> policy.enteredForeground(pkg)
                rebuilt.pending[pkg] != null -> {
                    val restored = rebuilt.pending.getValue(pkg)
                    policy.restoreBackground(pkg, restored.leftAt, restored.delayMinutes)
                }
                else -> policy.cancel(pkg) // stopped or no process: never retain/build a timer
            }
        }
        lastReconcileTime = now
    }

    private fun pollUsageEvents(active: Map<String, Int>, now: Long) {
        if (lastUsageQueryTime == 0L) return
        val records = queryUsageEvents((lastUsageQueryTime - OVERLAP_MS).coerceAtLeast(now - HISTORY_MS), now)
        records.sortedBy { it.time }.forEach { event ->
            if (!eventDeduplicator.accept(event)) return@forEach
            when (event.type) {
                UsageEventTypes.RESUMED -> {
                    val previous = foreground
                    if (previous != null && previous != event.packageName) observeDeparture(previous, event.time, active, "被 ${event.packageName} 覆盖")
                    if (event.packageName in active && policy.contains(event.packageName)) {
                        policy.enteredForeground(event.packageName)
                        log.add("${event.packageName} 返回前台，取消后台计时")
                    }
                    if (previous != event.packageName) log.add("前台切换：${previous ?: "无"} → ${event.packageName}")
                    foreground = event.packageName
                }
                UsageEventTypes.PAUSED, UsageEventTypes.STOPPED -> {
                    if (event.packageName == foreground) {
                        observeDeparture(event.packageName, event.time, active, if (event.type == UsageEventTypes.PAUSED) "PAUSED" else "STOPPED")
                        foreground = null
                    }
                }
            }
        }
        lastUsageQueryTime = now
    }

    private fun observeDeparture(pkg: String, at: Long, active: Map<String, Int>, reason: String) {
        val delay = active[pkg] ?: return
        policy.leftForeground(pkg, at, delay)
        log.add("$pkg 观察离开前台（$reason），建立后台计时 $delay 分钟")
    }

    private fun updateForeground(current: String?, active: Map<String, Int>, now: Long, reason: String) {
        if (current == foreground) return
        foreground?.let { observeDeparture(it, now, active, reason) }
        if (current != null && current in active && policy.contains(current)) {
            policy.enteredForeground(current)
            log.add("$current 当前前台，取消后台计时")
        }
        foreground = current
    }

    private fun queryUsageEvents(from: Long, to: Long): List<UsageEventRecord> {
        val events = (getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager).queryEvents(from, to)
        val event = UsageEvents.Event()
        return buildList {
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val type = when (event.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> UsageEventTypes.RESUMED
                    UsageEvents.Event.ACTIVITY_PAUSED -> UsageEventTypes.PAUSED
                    UsageEvents.Event.ACTIVITY_STOPPED -> UsageEventTypes.STOPPED
                    else -> null
                }
                if (type != null && !event.packageName.isNullOrBlank()) add(UsageEventRecord(event.packageName, type, event.timeStamp))
            }
        }
    }

    override fun onDestroy() { log.add("休眠监控服务已销毁"); loopJob?.cancel(); scope.cancel(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL = "sleep_policy"
        private const val POLL_MS = 2_000L
        private const val OVERLAP_MS = 2_000L
        private const val RECONCILE_MS = 15_000L
        private const val HISTORY_MS = 24 * 60 * 60 * 1_000L
    }
}
