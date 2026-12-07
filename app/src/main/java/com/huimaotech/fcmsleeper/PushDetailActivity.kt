package com.huimaotech.fcmsleeper

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors
import com.huimaotech.fcmsleeper.data.AppCatalogCache
import com.huimaotech.fcmsleeper.data.AppIconLoader
import com.huimaotech.fcmsleeper.data.VendorPushClassifier
import com.huimaotech.fcmsleeper.data.VendorPushComponentCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PushDetailActivity : AppCompatActivity() {
    private lateinit var pkg: String
    override fun onCreate(state: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this); enableEdgeToEdge(); super.onCreate(state); SystemBars.apply(this)
        pkg = intent.getStringExtra(EXTRA_PACKAGE).orEmpty(); if (pkg.isBlank()) { finish(); return }
        setContentView(R.layout.activity_push_detail)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.pushRoot)) { _, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            findViewById<View>(R.id.pushToolbar).apply { setPadding(b.left, b.top, b.right, 0); layoutParams.height = dp(80) + b.top }
            findViewById<View>(R.id.pushScroll).setPadding(b.left, 0, b.right, b.bottom)
            insets
        }
        setSupportActionBar(findViewById(R.id.pushToolbar)); supportActionBar?.setDisplayHomeAsUpEnabled(true)
        bindHero(); bindActions(); scanComponents()
    }
    override fun onSupportNavigateUp() = true.also { finish() }

    private fun bindHero() {
        val cached = AppCatalogCache.current().firstOrNull { it.packageName == pkg }
        findViewById<TextView>(R.id.pushName).text = cached?.label ?: intent.getStringExtra(EXTRA_LABEL) ?: pkg
        findViewById<TextView>(R.id.pushPackage).text = pkg
        AppIconLoader.load(findViewById(R.id.pushIcon), pkg)
        val supported = cached?.fcmSupported ?: intent.getBooleanExtra(EXTRA_FCM_SUPPORTED, false)
        val registered = cached?.fcmRegistered ?: intent.getBooleanExtra(EXTRA_FCM_REGISTERED, false)
        findViewById<TextView>(R.id.pushFcm).text = when {
            registered -> "检测到 FCM 组件；GMS 数据中存在注册记录，实际状态可能随系统变化。"
            supported -> "检测到 FCM 组件，可接收基于 Google Play 服务的推送。"
            else -> "未检测到 FCM 组件，此应用可能不使用 Google FCM 推送。"
        }
        val card = findViewById<MaterialCardView>(R.id.fcmCard)
        val title = findViewById<TextView>(R.id.fcmTitle)
        val body = findViewById<TextView>(R.id.pushFcm)
        val pill = findViewById<TextView>(R.id.fcmPill)
        val icon = findViewById<ImageView>(R.id.fcmStatusIcon)
        val positive = supported || registered
        val containerAttr = if (positive) com.google.android.material.R.attr.colorTertiaryContainer else com.google.android.material.R.attr.colorErrorContainer
        val onAttr = if (positive) com.google.android.material.R.attr.colorOnTertiaryContainer else com.google.android.material.R.attr.colorOnErrorContainer
        val container = MaterialColors.getColor(card, containerAttr)
        val onColor = MaterialColors.getColor(card, onAttr)
        card.setCardBackgroundColor(container)
        title.setTextColor(onColor); body.setTextColor(onColor); pill.setTextColor(onColor); icon.setColorFilter(onColor)
        pill.text = when { registered -> "已注册"; supported -> "支持"; else -> "不支持" }
        pill.background = GradientDrawable().apply { cornerRadius = dp(999).toFloat(); setColor(withAlpha(onColor, 0x18)) }
    }
    private fun bindActions() {
        findViewById<View>(R.id.copyPackage).setOnClickListener {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("包名", pkg)); Toast.makeText(this, "已复制包名", Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.pushBattery).setOnClickListener {
            runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))) }
                .onFailure { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        findViewById<View>(R.id.pushSettings).setOnClickListener { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))) }
        findViewById<View>(R.id.pushMarket).setOnClickListener {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))) }
                .onFailure { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))) }
        }
    }
    private fun scanComponents() {
        lifecycleScope.launch {
            val results = runCatching {
                withContext(Dispatchers.IO) {
                    VendorPushComponentCache.get(pkg) ?: run {
                        val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or
                            PackageManager.GET_SERVICES or PackageManager.GET_PROVIDERS
                        val info = if (Build.VERSION.SDK_INT >= 33) {
                            packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
                        } else {
                            @Suppress("DEPRECATION")
                            packageManager.getPackageInfo(pkg, flags)
                        }
                        // Keep every array statically homogeneous. Combining the four arrays into a
                        // Sequence makes ART infer a verifier-unsafe common component type on some OSes.
                        val names: MutableList<String> = mutableListOf()
                        info.activities?.forEach { component: ActivityInfo -> names.add(component.name) }
                        info.receivers?.forEach { component: ActivityInfo -> names.add(component.name) }
                        info.services?.forEach { component: ServiceInfo -> names.add(component.name) }
                        info.providers?.forEach { component: ProviderInfo -> names.add(component.name) }
                        VendorPushClassifier.classify(names.asSequence()).also { VendorPushComponentCache.put(pkg, it) }
                    }
                }
            }.getOrElse { error ->
                when (error) {
                    is PackageManager.NameNotFoundException -> showComponentFailure()
                    else -> showComponentFailure()
                }
                return@launch
            }
            renderVendorRows(results)
        }
    }

    private fun showComponentFailure() {
        val host = findViewById<LinearLayout>(R.id.vendorRows)
        host.removeAllViews()
        host.addView(TextView(this).apply {
            setPadding(dp(18), dp(18), dp(18), dp(18))
            text = "组件检测失败，请稍后重试"
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
        })
    }

    private fun renderVendorRows(results: List<com.huimaotech.fcmsleeper.data.VendorPushResult>) {
        val host = findViewById<LinearLayout>(R.id.vendorRows); host.removeAllViews()
        results.forEachIndexed { index, result ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(18), dp(12), dp(18), dp(12)); minimumHeight = dp(64)
            }
            row.addView(TextView(this).apply {
                text = result.vendor.title
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply {
                text = if (result.detected) "支持" else "不支持"
                val attr = if (result.detected) com.google.android.material.R.attr.colorPrimary else com.google.android.material.R.attr.colorOnSurfaceVariant
                val color = MaterialColors.getColor(this, attr); setTextColor(color)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = GradientDrawable().apply { cornerRadius = dp(999).toFloat(); setColor(withAlpha(color, 0x18)) }
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelLarge)
            })
            host.addView(row, LinearLayout.LayoutParams(-1, -2))
            if (index != results.lastIndex) host.addView(View(this).apply {
                setBackgroundColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOutlineVariant))
            }, LinearLayout.LayoutParams(-1, dp(1)).apply { marginStart = dp(18); marginEnd = dp(18) })
        }
    }
    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    companion object { const val EXTRA_PACKAGE="package_name"; const val EXTRA_LABEL="app_label"; const val EXTRA_FCM_SUPPORTED="fcm_supported"; const val EXTRA_FCM_REGISTERED="fcm_registered" }
}
