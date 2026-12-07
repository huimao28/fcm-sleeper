package com.huimaotech.fcmsleeper.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.huimaotech.fcmsleeper.data.EventLog

class ServiceRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        EventLog(context).add("收到恢复事件：${intent.action}")
        SleepMonitorStarter.sync(context)
    }
}
