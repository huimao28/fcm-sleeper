package com.huimaotech.fcmsleeper.service

import android.content.Context
import com.huimaotech.fcmsleeper.IShellService
import com.huimaotech.fcmsleeper.data.FcmDumpParser
import com.huimaotech.fcmsleeper.data.FcmSupportParser

/** Privileged Shizuku process. Large command output is parsed here and never crosses Binder. */
class ShellUserService() : IShellService.Stub() {
    @Suppress("UNUSED_PARAMETER") constructor(context: Context) : this()

    override fun execute(args: Array<String>): String = runRequired(args)

    override fun queryFcmPackages(): String {
        val installed = runOptional(arrayOf("pm", "list", "packages", "-3")).lineSequence()
            .map { it.removePrefix("package:").trim() }.filter(String::isNotEmpty).toHashSet()
        check(installed.isNotEmpty()) { "无法读取第三方应用列表" }

        // Manifest capability is stable; registration is transient and GMS-version dependent.
        val serviceDump = runOptional(arrayOf("cmd", "package", "query-services", "--brief", "-a", "com.google.firebase.MESSAGING_EVENT"))
        val supported = FcmSupportParser.parseQueryServices(serviceDump).filterTo(sortedSetOf(), installed::contains)
        val gcmDump = runOptional(arrayOf("dumpsys", "activity", "service", "com.google.android.gms/.gcm.GcmService"))
        val registered = FcmDumpParser.parse(gcmDump).filterTo(sortedSetOf(), installed::contains)
        check(supported.isNotEmpty() || registered.isNotEmpty()) { "未发现 FCM 能力或注册；请确认 GMS 正常运行后重试" }
        return buildString {
            supported.forEach { append("S\t").append(it).append('\n') }
            registered.forEach { append("R\t").append(it).append('\n') }
        }
    }

    override fun queryPackageStates(packages: Array<String>): String {
        val valid = packages.distinct().filter { it.matches(Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")) }.take(200)
        if (valid.isEmpty()) return ""
        // One compact process snapshot also catches secondary processes (package:service)
        // without spawning pidof once per managed package.
        val processNames = runOptional(arrayOf("ps", "-A", "-o", "NAME")).lineSequence()
            .map(String::trim).filter(String::isNotEmpty).toHashSet()
        return valid.joinToString("\n") { pkg ->
            val dump = runOptional(arrayOf("dumpsys", "package", pkg))
            val stopped = Regex("stopped=(true|false)").find(dump)?.groupValues?.get(1) ?: "false"
            val running = processNames.any { it == pkg || it.startsWith("$pkg:") }
            "$pkg\t${if (running) 1 else 0}\t${if (stopped == "true") 1 else 0}"
        }
    }

    private fun runOptional(args: Array<String>): String = runCatching { runRequired(args) }.getOrDefault("")
    private fun runRequired(args: Array<String>): String {
        require(args.isNotEmpty())
        val process = ProcessBuilder(*args).redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        check(process.waitFor() == 0) { text.take(500).ifBlank { "命令执行失败" } }
        return text
    }

    fun destroy() = System.exit(0)
}
