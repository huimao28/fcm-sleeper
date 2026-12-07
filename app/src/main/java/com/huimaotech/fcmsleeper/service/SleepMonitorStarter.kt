package com.huimaotech.fcmsleeper.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.huimaotech.fcmsleeper.data.EventLog
import com.huimaotech.fcmsleeper.data.MonitorRuntimeStore
import com.huimaotech.fcmsleeper.data.PolicyGroupRepository
import com.huimaotech.fcmsleeper.data.UsageAccessChecker

object SleepMonitorStarter {
    fun sync(context: Context) {
        val app = context.applicationContext
        val enabled = PolicyGroupRepository(app).groups().any { it.enabled && it.packages.isNotEmpty() }
        if (enabled && UsageAccessChecker.isAllowed(app)) {
            runCatching { ContextCompat.startForegroundService(app, Intent(app, SleepMonitorService::class.java)) }
                .onFailure { EventLog(app).add("休眠监控服务启动失败：${it.message ?: it.javaClass.simpleName}") }
        } else if (!enabled) {
            app.stopService(Intent(app, SleepMonitorService::class.java))
            MonitorRuntimeStore.clear()
            EventLog(app).add("全部策略停用，休眠监控服务已停止")
        }
    }
}
