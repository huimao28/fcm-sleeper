package com.huimaotech.fcmsleeper.data

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.huimaotech.fcmsleeper.IShellService
import com.huimaotech.fcmsleeper.policy.PackageRules
import com.huimaotech.fcmsleeper.service.ShellUserService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/** Shizuku UserService 网关：仅暴露固定命令，包名作为独立 argv，杜绝 shell 注入。 */
class ShizukuShell {
    fun available() = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
    fun authorized() = available() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    fun requestPermission(code: Int = 41) = Shizuku.requestPermission(code)

    private suspend fun service(): IShellService {
        cached?.let { if (it.asBinder().isBinderAlive) return it }
        val deferred = CompletableDeferred<IShellService>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) { IShellService.Stub.asInterface(binder)?.let { cached=it; deferred.complete(it) } }
            override fun onServiceDisconnected(name: ComponentName?) { cached=null }
        }
        val args = Shizuku.UserServiceArgs(ComponentName("com.huimaotech.fcmsleeper", ShellUserService::class.java.name)).processNameSuffix("shell-v6").debuggable(false).version(6)
        Shizuku.bindUserService(args, connection)
        return deferred.await()
    }
    private suspend fun exec(args: Array<String>): Result<String> = withContext(Dispatchers.IO) { runCatching { check(authorized()){"Shizuku 未授权"}; service().execute(args) } }
    suspend fun queryFcmPackages(): Result<FcmDiscovery> = withContext(Dispatchers.IO) {
        runCatching {
            check(authorized()) { "Shizuku 未授权" }
            FcmDiscoveryParser.parse(service().queryFcmPackages())
        }
    }
    suspend fun queryPackageStates(packages: Set<String>): Result<Map<String, CompactProcessState>> = withContext(Dispatchers.IO) {
        runCatching {
            check(authorized()) { "Shizuku 未授权" }
            service().queryPackageStates(packages.toTypedArray()).lineSequence().mapNotNull { line ->
                val p=line.split('\t'); if(p.size!=3 || !PackageRules.isValid(p[0])) null else p[0] to CompactProcessState(p[0],p[1]=="1",p[2]=="1")
            }.toMap()
        }
    }
    suspend fun kill(packageName: String): Result<Unit> = validated(packageName) { exec(arrayOf("am", "kill", packageName)).map{} }
    suspend fun isStopped(packageName: String): Result<Boolean> = validated(packageName) { exec(arrayOf("dumpsys", "package", packageName)).map { Regex("stopped=(true|false)").find(it)?.groupValues?.get(1)?.toBooleanStrictOrNull() ?: false } }
    private suspend fun <T> validated(pkg:String, block:suspend()->Result<T>):Result<T> = if(PackageRules.isValid(pkg)) block() else Result.failure(IllegalArgumentException("非法包名"))
    companion object { @Volatile private var cached: IShellService? = null }
}
