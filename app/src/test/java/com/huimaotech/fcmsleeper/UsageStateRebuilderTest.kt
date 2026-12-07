package com.huimaotech.fcmsleeper

import com.huimaotech.fcmsleeper.policy.*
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
