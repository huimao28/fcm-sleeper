package com.huimaotech.fcmsleeper.policy

/** Framework-free UsageEvents model so startup reconstruction is deterministic and unit-testable. */
data class UsageEventRecord(val packageName: String, val type: Int, val time: Long)

object UsageEventTypes {
    const val RESUMED = 1
    const val PAUSED = 2
    const val STOPPED = 3
}

data class ManagedProcessState(val running: Boolean, val stopped: Boolean)
data class RebuiltUsageState(
    val foregroundPackage: String?,
    val pending: Map<String, PendingSleep>,
    val lastProcessedTime: Long
)

/** Reconstructs foreground and managed-app departure times from a historical event window. */
object UsageStateRebuilder {
    fun rebuild(
        events: Iterable<UsageEventRecord>,
        activeDelays: Map<String, Int>,
        processes: Map<String, ManagedProcessState>,
        now: Long
    ): RebuiltUsageState {
        val ordered = events.asSequence().filter { it.time <= now }.sortedBy { it.time }.toList()
        var foreground: String? = null
        val lastResumed = mutableMapOf<String, Long>()
        val lastExited = mutableMapOf<String, Long>()
        val coveredAt = mutableMapOf<String, Long>()
        var watermark = 0L
        ordered.forEach { event ->
            watermark = maxOf(watermark, event.time)
            when (event.type) {
                UsageEventTypes.RESUMED -> {
                    val previous = foreground
                    if (previous != null && previous != event.packageName)
                        coveredAt[previous] = event.time
                    foreground = event.packageName
                    if (event.packageName in activeDelays) lastResumed[event.packageName] = event.time
                }
                UsageEventTypes.PAUSED, UsageEventTypes.STOPPED -> {
                    if (event.packageName in activeDelays) lastExited[event.packageName] = event.time
                    if (foreground == event.packageName) foreground = null
                }
            }
        }
        val pending = buildMap {
            activeDelays.forEach { (pkg, delay) ->
                require(delay in setOf(1, 5, 10, 30))
                val process = processes[pkg]
                if (pkg == foreground || process?.running != true || process.stopped) return@forEach
                // An explicit lifecycle exit is strongest. A later RESUMED from another package
                // proves the old package left even if OEM UsageEvents omitted PAUSED/STOPPED.
                val resumed = lastResumed[pkg]
                val explicit = lastExited[pkg]
                val covered = coveredAt[pkg]?.takeIf { resumed != null && it >= resumed }
                val leftAt = explicit?.takeIf { resumed == null || it >= resumed } ?: covered ?: now
                put(pkg, PendingSleep(pkg, leftAt.coerceAtMost(now), delay))
            }
        }
        return RebuiltUsageState(foreground, pending, watermark)
    }
}

/** Deduplicates the small overlap between consecutive UsageEvents queries. */
class UsageEventDeduplicator {
    private var watermark = Long.MIN_VALUE
    private val keysAtWatermark = mutableSetOf<String>()

    fun accept(event: UsageEventRecord): Boolean {
        if (event.time < watermark) return false
        val key = "${event.packageName}\u0000${event.type}"
        if (event.time > watermark) {
            watermark = event.time
            keysAtWatermark.clear()
        }
        return keysAtWatermark.add(key)
    }

    fun watermark(): Long = if (watermark == Long.MIN_VALUE) 0L else watermark
}
