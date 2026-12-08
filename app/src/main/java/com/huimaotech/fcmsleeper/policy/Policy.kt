package com.huimaotech.fcmsleeper.policy

object PackageRules {
    private val valid = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    fun isValid(name: String) = valid.matches(name) && name.length <= 255
    fun isHardExcluded(name: String, self: String) = name == self || name == "com.google.android.gms"
}

data class PendingSleep(val packageName: String, val leftAt: Long, val delayMinutes: Int) {
    val dueAt: Long get() = leftAt + delayMinutes * 60_000L
}

class DelayPolicy {
    private val pending = mutableMapOf<String, PendingSleep>()
    fun leftForeground(pkg: String, now: Long, delayMinutes: Int) {
        require(delayMinutes in setOf(1, 5, 10, 30))
        pending[pkg] = PendingSleep(pkg, now, delayMinutes)
    }
    /** Keeps an existing timer unless a reliable reconstruction proves an earlier departure. */
    fun restoreBackground(pkg: String, leftAt: Long, delayMinutes: Int) {
        require(delayMinutes in setOf(1, 5, 10, 30))
        val old = pending[pkg]
        if (old == null || leftAt < old.leftAt) pending[pkg] = PendingSleep(pkg, leftAt, delayMinutes)
        else if (old.delayMinutes != delayMinutes) pending[pkg] = old.copy(delayMinutes = delayMinutes)
    }
    fun enteredForeground(pkg: String) { pending.remove(pkg) }
    fun cancel(pkg: String) { pending.remove(pkg) }
    fun reconcile(activeDelays: Map<String, Int>) {
        pending.keys.retainAll(activeDelays.keys)
        pending.replaceAll { pkg, old ->
            val delay = activeDelays[pkg] ?: return@replaceAll old
            require(delay in setOf(1, 5, 10, 30))
            old.copy(delayMinutes = delay)
        }
    }
    fun cancelExcept(activePackages: Set<String>) { pending.keys.retainAll(activePackages) }
    fun pendingPackages(): Set<String> = pending.keys.toSet()
    fun pendingSnapshot(): List<PendingSleep> = pending.values.toList()
    fun due(now: Long): List<String> = pending.values.filter { it.dueAt <= now }.map { it.packageName }.also { names -> names.forEach(pending::remove) }
    fun contains(pkg: String) = pkg in pending
}
