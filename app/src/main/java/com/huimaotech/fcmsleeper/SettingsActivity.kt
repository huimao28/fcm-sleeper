package com.huimaotech.fcmsleeper
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.huimaotech.fcmsleeper.data.*
class SettingsFragment:Fragment(R.layout.fragment_settings){
 private val shell=ShizukuShell()
 override fun onViewCreated(v:View,s:Bundle?){v.findViewById<View>(R.id.settingsUsageAction).setOnClickListener{startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))};v.findViewById<View>(R.id.settingsShizukuAction).setOnClickListener{if(shell.available())shell.requestPermission()else requireContext().packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let(::startActivity)?:Toast.makeText(requireContext(),"未找到 Shizuku",Toast.LENGTH_LONG).show()};v.findViewById<View>(R.id.settingsLog).setOnClickListener{MaterialAlertDialogBuilder(requireContext()).setTitle("事件日志").setMessage(EventLog(requireContext()).rows().joinToString("\n").ifBlank{"暂无事件"}).setPositiveButton("关闭",null).show()};v.findViewById<View>(R.id.settingsGms).setOnClickListener{runCatching{startActivity(Intent().setComponent(ComponentName("com.google.android.gms","com.google.android.gms.gcm.GcmDiagnostics")))}.onFailure{Toast.makeText(requireContext(),"此设备的 GMS 诊断 Activity 不可用",Toast.LENGTH_LONG).show()}}}
 override fun onResume(){super.onResume();val v=requireView();val authorized=shell.authorized();val usage=UsageAccessChecker.isAllowed(requireContext());val notifications=Build.VERSION.SDK_INT<33||requireContext().checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED;v.findViewById<TextView>(R.id.settingsShizuku).text="Shizuku：${if(authorized)"已授权" else if(shell.available())"等待授权" else "未运行"}";v.findViewById<TextView>(R.id.settingsUsage).text="使用情况访问：${if(usage)"已授权" else "未授权"} · 通知：${if(notifications)"已授权" else "未授权（策略仍运行，但前台通知可能不可见）"}";v.findViewById<View>(R.id.settingsShizukuAction).visibility=if(authorized)View.GONE else View.VISIBLE;v.findViewById<View>(R.id.settingsUsageAction).visibility=if(usage)View.GONE else View.VISIBLE;com.huimaotech.fcmsleeper.service.SleepMonitorStarter.sync(requireContext())}
}
