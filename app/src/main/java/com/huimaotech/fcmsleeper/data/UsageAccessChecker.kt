package com.huimaotech.fcmsleeper.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context

object UsageAccessDecision {
    fun isAllowed(appOpMode: Int, usageEventsReadable: Boolean): Boolean =
        appOpMode == AppOpsManager.MODE_ALLOWED || usageEventsReadable
}

/** AppOps may report the per-package default while an OEM/UID-level mode is allow. */
object UsageAccessChecker {
    fun isAllowed(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName
        )
        return UsageAccessDecision.isAllowed(mode, hasReadableRecentEvents(context))
    }

    private fun hasReadableRecentEvents(context: Context): Boolean = try {
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        val events = manager.queryEvents(end - 24 * 60 * 60 * 1000L, end)
        events != null && events.hasNextEvent()
    } catch (_: SecurityException) { false }
      catch (_: RuntimeException) { false }
}
