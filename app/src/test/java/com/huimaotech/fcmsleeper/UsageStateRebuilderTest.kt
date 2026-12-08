package com.huimaotech.fcmsleeper

import com.huimaotech.fcmsleeper.policy.*
import com.huimaotech.fcmsleeper.data.MonitorRuntimeStore
import org.junit.Assert.*
import org.junit.Test

class UsageStateRebuilderTest {
    private val app = "com.example.managed"
    private val other = "com.example.other"
    private val active = mapOf(app to 1)

    @Test fun startupRestoresAlreadyBackgroundRunningApp() {
        val state = UsageStateRebuilder.rebuild(
            listOf(
                UsageEventRecord(app, UsageEventTypes.RESUMED, 1_000),
                UsageEventRecord(app, UsageEventTypes.PAUSED, 2_000),
                UsageEventRecord(other, UsageEventTypes.RESUMED, 2_100)
            ), active, mapOf(app to ManagedProcessState(running = true, stopped = false)), 5_000
        )
        assertEquals(other, state.foregroundPackage)
        assertEquals(2_000L, state.pending[app]?.leftAt)
    }

    @Test fun currentForegroundAppNeverGetsPending() {
        val state = UsageStateRebuilder.rebuild(
            listOf(UsageEventRecord(app, UsageEventTypes.RESUMED, 1_000)),
            active, mapOf(app to ManagedProcessState(true, false)), 5_000
        )
        assertEquals(app, state.foregroundPackage)
        assertFalse(state.pending.containsKey(app))
    }

    @Test fun noProcessOrStoppedAppNeverGetsPending() {
        val events = listOf(
            UsageEventRecord(app, UsageEventTypes.RESUMED, 1_000),
            UsageEventRecord(app, UsageEventTypes.STOPPED, 2_000)
        )
        assertFalse(UsageStateRebuilder.rebuild(events, active, emptyMap(), 5_000).pending.containsKey(app))
        assertFalse(UsageStateRebuilder.rebuild(events, active, mapOf(app to ManagedProcessState(true, true)), 5_000).pending.containsKey(app))
    }

    @Test fun resumedThenCoveredByAnotherResumeUsesCoverTime() {
        val state = UsageStateRebuilder.rebuild(
            listOf(
                UsageEventRecord(app, UsageEventTypes.RESUMED, 1_000),
                UsageEventRecord(other, UsageEventTypes.RESUMED, 3_000)
            ), active, mapOf(app to ManagedProcessState(true, false)), 5_000
        )
        assertEquals(3_000L, state.pending[app]?.leftAt)
    }

    @Test fun newlyEnabledPolicyGetsBaselineAndUnknownHistoryStartsNow() {
        val first = UsageStateRebuilder.rebuild(emptyList(), emptyMap(), emptyMap(), 5_000)
        assertTrue(first.pending.isEmpty())
        val added = UsageStateRebuilder.rebuild(
            emptyList(), active, mapOf(app to ManagedProcessState(true, false)), 5_000
        )
        assertEquals(5_000L, added.pending[app]?.leftAt)
    }

    @Test fun threeMinutesAlreadyBackgroundLeavesTwoMinutesOfFiveMinuteDelay() {
        val now = 10 * 60_000L
        val leftAt = now - 3 * 60_000L
        val state = UsageStateRebuilder.rebuild(
            listOf(
                UsageEventRecord(app, UsageEventTypes.RESUMED, leftAt - 1_000),
                UsageEventRecord(app, UsageEventTypes.PAUSED, leftAt),
                UsageEventRecord(other, UsageEventTypes.RESUMED, leftAt + 100)
            ), mapOf(app to 5), mapOf(app to ManagedProcessState(true, false)), now
        )
        assertEquals(2 * 60_000L, state.pending.getValue(app).dueAt - now)
    }

    @Test fun existingPendingIsNotResetButReliableEarlierDepartureWins() {
        val policy = DelayPolicy()
        policy.leftForeground(app, 5_000, 5)
        policy.restoreBackground(app, 7_000, 5)
        assertEquals(5_000L, policy.pendingSnapshot().single().leftAt)
        policy.restoreBackground(app, 2_000, 5)
        assertEquals(2_000L, policy.pendingSnapshot().single().leftAt)
    }

    @Test fun manualKillClearsPendingAndIncrementsRevision() {
        MonitorRuntimeStore.publish(null, listOf(PendingSleep(app, 1_000, 5)))
        val before = MonitorRuntimeStore.revision.value
        MonitorRuntimeStore.markKilled(app)
        assertNull(MonitorRuntimeStore.pending(app))
        assertTrue(MonitorRuntimeStore.revision.value > before)
    }

    @Test fun returningForegroundCancelsExistingPending() {
        val policy = DelayPolicy()
        policy.leftForeground(app, 1_000, 5)
        policy.enteredForeground(app)
        assertFalse(policy.contains(app))
    }

    @Test fun overlapWindowEventsAreProcessedOnlyOnce() {
        val dedup = UsageEventDeduplicator()
        val old = UsageEventRecord(app, UsageEventTypes.RESUMED, 1_000)
        val next = UsageEventRecord(other, UsageEventTypes.RESUMED, 2_000)
        assertTrue(dedup.accept(old))
        assertFalse(dedup.accept(old))
        assertTrue(dedup.accept(next))
        assertFalse(dedup.accept(old))
        assertFalse(dedup.accept(next))
        assertEquals(2_000, dedup.watermark())
    }
}
