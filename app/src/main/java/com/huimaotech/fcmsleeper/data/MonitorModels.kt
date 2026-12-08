package com.huimaotech.fcmsleeper.data

import com.huimaotech.fcmsleeper.policy.PendingSleep
import java.util.concurrent.ConcurrentHashMap

/** In-process status bridge from the foreground policy service to monitoring UI. */
object MonitorRuntimeStore {
    private val pending = ConcurrentHashMap<String, PendingSleep>()
    private val forcedSleeping = ConcurrentHashMap.newKeySet<String>()
    private val _revision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val revision: kotlinx.coroutines.flow.StateFlow<Long> = _revision
    @Volatile var foregroundPackage: String? = null
        private set

    fun publish(foreground: String?, rows: Collection<PendingSleep>) {
        val replacement = rows.associateBy { it.packageName }
        if (foregroundPackage == foreground && pending.toMap() == replacement) return
        foregroundPackage = foreground
        pending.clear(); pending.putAll(replacement)
        bump()
    }
    fun pending(pkg: String): PendingSleep? = pending[pkg]
    fun isForcedSleeping(pkg: String): Boolean = pkg in forcedSleeping
    fun markKilled(pkg: String) { pending.remove(pkg); forcedSleeping.add(pkg); bump() }
    /** Clears the optimistic killed marker only after a fresh process query can reveal FCM restart. */
    fun processQueryCompleted(packages: Collection<String>) {
        if (forcedSleeping.removeAll(packages.toSet())) bump()
    }
    fun clear() {
        if (foregroundPackage == null && pending.isEmpty() && forcedSleeping.isEmpty()) return
        foregroundPackage = null; pending.clear(); forcedSleeping.clear(); bump()
    }
    private fun bump() { _revision.value = _revision.value + 1L }
}

enum class MonitorState { FOREGROUND, PENDING, RUNNING, SLEEPING, STOPPED_ERROR, SHIZUKU_UNAVAILABLE }
data class CompactProcessState(val packageName: String, val running: Boolean, val stopped: Boolean)
data class MonitorRow(val packageName: String, val label: String, val groupName: String, val delayMinutes: Int, val state: MonitorState, val dueAt: Long? = null)

object MonitorStateMapper {
    fun map(isForeground: Boolean, pendingDueAt: Long?, process: CompactProcessState?, shizukuAvailable: Boolean): MonitorState = when {
        !shizukuAvailable -> MonitorState.SHIZUKU_UNAVAILABLE
        process?.stopped == true -> MonitorState.STOPPED_ERROR
        isForeground -> MonitorState.FOREGROUND
        pendingDueAt != null -> MonitorState.PENDING
        process?.running == true -> MonitorState.RUNNING
        else -> MonitorState.SLEEPING
    }
    fun remainingText(dueAt: Long, now: Long): String {
        val seconds = ((dueAt - now).coerceAtLeast(0) + 999) / 1000
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }
}
