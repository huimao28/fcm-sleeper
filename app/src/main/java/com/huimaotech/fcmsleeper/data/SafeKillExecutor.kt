package com.huimaotech.fcmsleeper.data

import com.huimaotech.fcmsleeper.policy.PackageRules

data class SafeKillResult(val packageName: String, val executed: Boolean, val success: Boolean, val reason: String)

/** Single safety boundary shared by scheduled and manual group execution. */
class SafeKillExecutor(private val selfPackage: String, private val shell: ShizukuShell) {
    suspend fun execute(pkg: String, foreground: String?): SafeKillResult {
        if (!PackageRules.isValid(pkg)) return SafeKillResult(pkg, false, false, "非法包名")
        if (PackageRules.isHardExcluded(pkg, selfPackage)) return SafeKillResult(pkg, false, false, "安全排除")
        if (pkg == foreground) return SafeKillResult(pkg, false, false, "当前前台应用")
        val command = shell.kill(pkg)
        if (command.isFailure) return SafeKillResult(pkg, true, false, command.exceptionOrNull()?.message ?: "am kill 失败")
        val stopped = shell.isStopped(pkg).getOrElse { return SafeKillResult(pkg, true, false, "无法校验 stopped 状态") }
        return if (!stopped) SafeKillResult(pkg, true, true, "am kill 成功（stopped=false）")
        else SafeKillResult(pkg, true, false, "stopped 状态异常")
    }
}
