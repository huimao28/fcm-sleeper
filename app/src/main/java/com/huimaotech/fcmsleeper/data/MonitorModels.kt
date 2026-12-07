package com.huimaotech.fcmsleeper.data

import com.huimaotech.fcmsleeper.policy.PendingSleep
import java.util.concurrent.ConcurrentHashMap

/** In-process status bridge from the foreground policy service to monitoring UI. */
object MonitorRuntimeStore {
    @Volatile var foregroundPackage: String? = null
    private val pending = ConcurrentHashMap<String, PendingSleep>()
    fun setPending(rows: Collection<PendingSleep>) { pending.clear(); rows.forEach { pending[it.packageName] = it } }
    fun pending(pkg: String): PendingSleep? = pending[pkg]
    fun clear() { foregroundPackage = null; pending.clear() }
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
