package com.huimaotech.fcmsleeper

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.color.DynamicColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.huimaotech.fcmsleeper.data.AppIconLoader
import com.huimaotech.fcmsleeper.data.AppRepository
import com.huimaotech.fcmsleeper.data.EventLog
import com.huimaotech.fcmsleeper.data.FcmDiscovery
import com.huimaotech.fcmsleeper.data.ManagedApp
import com.huimaotech.fcmsleeper.data.ShizukuShell
import com.huimaotech.fcmsleeper.data.UsageAccessChecker
import com.huimaotech.fcmsleeper.service.SleepMonitorService
import kotlinx.coroutines.launch

class AppDetailActivity : AppCompatActivity() {
    private val repo by lazy { AppRepository(this) }
    private val groupRepo by lazy { com.huimaotech.fcmsleeper.data.PolicyGroupRepository(this) }
    private val shell = ShizukuShell()
    private lateinit var packageNameValue: String
    private var app: ManagedApp? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        SystemBars.apply(this)
        //(savedInstanceState)
        packageNameValue = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        if (packageNameValue.isBlank()) { finish(); return }
        setContentView(R.layout.activity_app_detail)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.detailRoot)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            findViewById<View>(R.id.detailToolbar).apply { setPadding(bars.left, bars.top, bars.right, 0); layoutParams.height = dp(64) + bars.top }
            findViewById<View>(R.id.detailScroll).setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }
        setSupportActionBar(findViewById(R.id.detailToolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "应用详情"
        bindActions()
        bindCachedHero()
        bindPolicy(packageNameValue)
        bindMonitoringSummary()
        bindShizuku()
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onResume() {
        super.onResume()
        if (::packageNameValue.isInitialized) bindShizuku()
    }

    private fun bindCachedHero() {
        val cached = com.huimaotech.fcmsleeper.data.AppCatalogCache.current().firstOrNull { it.packageName == packageNameValue }
        cached?.let { app = it }
        val label = cached?.label ?: intent.getStringExtra(EXTRA_LABEL) ?: packageNameValue
        val supported = cached?.fcmSupported ?: intent.getBooleanExtra(EXTRA_FCM_SUPPORTED, false)
        val registered = cached?.fcmRegistered ?: intent.getBooleanExtra(EXTRA_FCM_REGISTERED, false)
        findViewById<TextView>(R.id.detailName).text = label
        findViewById<TextView>(R.id.detailPackage).text = packageNameValue
        findViewById<TextView>(R.id.detailFcm).text = when {
            registered -> "FCM 已注册，可接收推送"
            supported -> "检测到 FCM 组件"
            else -> "未检测到 FCM 组件"
        }
        AppIconLoader.load(findViewById(R.id.detailIcon), packageNameValue)
    }

    private fun bindMonitoringSummary() {
        val group = groupRepo.groupForPackage(packageNameValue)
        val pending = com.huimaotech.fcmsleeper.data.MonitorRuntimeStore.pending(packageNameValue)
        findViewById<TextView>(R.id.monitorSummary).text = when {
            group == null -> "未加入策略组"
            pending != null -> "${group.name} · 延时 ${group.delayMinutes} 分钟 · 后台等待休眠"
            com.huimaotech.fcmsleeper.data.MonitorRuntimeStore.foregroundPackage == packageNameValue -> "${group.name} · 当前前台"
            else -> "${group.name} · 延时 ${group.delayMinutes} 分钟"
        }
    }

    private fun bindPolicy(packageName: String) {
        val policy = findViewById<MaterialSwitch>(R.id.policySwitch)
        val delayGroup = findViewById<MaterialButtonToggleGroup>(R.id.delayGroup)
        val ids = mapOf(1 to R.id.delay1, 5 to R.id.delay5, 10 to R.id.delay10, 30 to R.id.delay30)
        policy.setOnCheckedChangeListener(null)
        policy.isChecked = groupRepo.isManaged(packageName)
        delayGroup.check(ids[groupRepo.delayFor(packageName)] ?: R.id.delay5)
        delayGroup.addOnButtonCheckedListener { _, checkedId, checked ->
            if (checked) ids.entries.firstOrNull { it.value == checkedId }?.key?.let { groupRepo.setAppDelay(packageName, it) }
        }
        policy.setOnCheckedChangeListener { _, enabled ->
            groupRepo.setAppEnabled(packageName, enabled)
            bindMonitoringSummary()
            if (enabled) {
                if (UsageAccessChecker.isAllowed(this)) ContextCompat.startForegroundService(this, Intent(this, SleepMonitorService::class.java))
                else {
                    Toast.makeText(this, "请授予使用情况访问权限以运行延时策略", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
            }
        }
    }

    private fun loadApp() {
        lifecycleScope.launch {
            var discovery = FcmDiscovery(emptySet(), emptySet())
            if (shell.authorized()) shell.queryFcmPackages().onSuccess { discovery = it }
            app = repo.load(discovery).apps.firstOrNull { it.packageName == packageNameValue }
            val item = app
            if (item == null) {
                Toast.makeText(this@AppDetailActivity, "应用已卸载或不可访问", Toast.LENGTH_LONG).show()
                finish()
            } else bind(item)
        }
    }

    private fun bind(item: ManagedApp) {
        AppIconLoader.load(findViewById(R.id.detailIcon), item.packageName)
        findViewById<TextView>(R.id.detailName).text = item.label
        findViewById<TextView>(R.id.detailPackage).text = item.packageName
        findViewById<TextView>(R.id.detailFcm).text = when {
            item.fcmRegistered -> "FCM 已注册，可接收推送"
            item.fcmSupported -> "检测到 FCM 组件"
            else -> "未检测到 FCM 组件"
        }
        val policy = findViewById<MaterialSwitch>(R.id.policySwitch)
        val delayGroup = findViewById<MaterialButtonToggleGroup>(R.id.delayGroup)
        val ids = mapOf(1 to R.id.delay1, 5 to R.id.delay5, 10 to R.id.delay10, 30 to R.id.delay30)
        policy.setOnCheckedChangeListener(null)
        policy.isChecked = groupRepo.isManaged(item.packageName)
        delayGroup.check(ids[groupRepo.delayFor(item.packageName)] ?: R.id.delay5)
        delayGroup.addOnButtonCheckedListener { _, checkedId, checked ->
            if (checked) ids.entries.firstOrNull { it.value == checkedId }?.key?.let { groupRepo.setAppDelay(item.packageName, it) }
        }
        policy.setOnCheckedChangeListener { _, enabled ->
            groupRepo.setAppEnabled(item.packageName, enabled)
            if (enabled) {
                if (UsageAccessChecker.isAllowed(this)) {
                    ContextCompat.startForegroundService(this, Intent(this, SleepMonitorService::class.java))
                } else {
                    Toast.makeText(this, "请授予使用情况访问权限以运行延时策略", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                }
            }
        }
        bindShizuku()
    }

    private fun bindActions() {
        findViewById<MaterialButton>(R.id.killNow).setOnClickListener { killNow() }
        findViewById<MaterialButton>(R.id.openBattery).setOnClickListener {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageNameValue"))
            runCatching { startActivity(intent) }.onFailure { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        findViewById<MaterialButton>(R.id.openDetails).setOnClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageNameValue")))
        }
    }

    private fun bindShizuku() {
        val status = findViewById<TextView>(R.id.shizukuStatus)
        val guide = findViewById<TextView>(R.id.shizukuGuide)
        val action = findViewById<MaterialButton>(R.id.shizukuAction)
        action.visibility = View.VISIBLE
        when {
            !shell.available() -> {
                status.text = "Shizuku 未运行"
                guide.text = "启动 Shizuku 后可安全执行 am kill。"
                action.text = "打开 Shizuku"
                action.setOnClickListener {
                    packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let(::startActivity)
                        ?: Toast.makeText(this, "未找到 Shizuku", Toast.LENGTH_LONG).show()
                }
            }
            !shell.authorized() -> {
                status.text = "Shizuku 等待授权"
                guide.text = "授权后仅执行 am kill，绝不 force-stop。"
                action.text = "请求授权"
                action.setOnClickListener { shell.requestPermission() }
            }
            else -> {
                status.text = "Shizuku 已连接"
                guide.text = "可立即结束后台进程，不改变应用 stopped 状态。"
                action.visibility = View.GONE
            }
        }
    }

    private fun killNow() {
        when {
            !shell.available() -> Toast.makeText(this, "Shizuku 未运行", Toast.LENGTH_LONG).show()
            !shell.authorized() -> { shell.requestPermission(); Toast.makeText(this, "请允许 Shizuku 授权", Toast.LENGTH_LONG).show() }
            else -> lifecycleScope.launch {
                val result = shell.kill(packageNameValue)
                val stopped = shell.isStopped(packageNameValue).getOrDefault(true)
                val success = result.isSuccess && !stopped
                val message = if (success) "$packageNameValue 已执行 am kill（stopped=false）" else "$packageNameValue 操作失败或 stopped 状态异常"
                EventLog(this@AppDetailActivity).add(message)
                Toast.makeText(this@AppDetailActivity, if (success) "已执行 am kill" else "执行失败或状态异常", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_PACKAGE = "package_name"
        const val EXTRA_LABEL = "app_label"
        const val EXTRA_FCM_SUPPORTED = "fcm_supported"
        const val EXTRA_FCM_REGISTERED = "fcm_registered"
    }
}
