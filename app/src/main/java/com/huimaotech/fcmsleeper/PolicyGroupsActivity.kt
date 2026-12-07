package com.huimaotech.fcmsleeper

import android.content.Intent
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.os.Bundle
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.huimaotech.fcmsleeper.data.*
import com.huimaotech.fcmsleeper.policy.PolicyGroup
import kotlinx.coroutines.launch

class PolicyGroupsFragment : Fragment(R.layout.fragment_policy_groups) {
    private val repo by lazy { PolicyGroupRepository(requireContext()) }
    private val shell = ShizukuShell()
    private val killer by lazy { SafeKillExecutor(requireContext().packageName, shell) }
    private lateinit var list: RecyclerView

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        list = view.findViewById(R.id.groupsList)
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val large = (resources.configuration.screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK) >= Configuration.SCREENLAYOUT_SIZE_LARGE
        list.layoutManager = if (large || widthDp >= 600) GridLayoutManager(requireContext(), (widthDp / 360).toInt().coerceAtLeast(2)) else LinearLayoutManager(requireContext())
        list.setPadding(list.paddingLeft, list.paddingTop, list.paddingRight, dp(104))
        view.findViewById<View>(R.id.usageAction).setOnClickListener { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        view.findViewById<View>(R.id.shizukuAction).setOnClickListener { if (shell.available()) shell.requestPermission() else requireContext().packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let(::startActivity) ?: Toast.makeText(requireContext(), "未找到 Shizuku", Toast.LENGTH_LONG).show() }
    }
    fun openNewGroup() = openEditor(null)

    override fun onResume() { super.onResume(); render(); bindPermissions() }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun render() {
        val groups = repo.groups()
        requireView().findViewById<View>(R.id.groupsEmpty).visibility = if (groups.isEmpty()) View.VISIBLE else View.GONE
        list.adapter = GroupAdapter(groups, ::openEditor, { group, enabled -> repo.setEnabled(group.id, enabled); com.huimaotech.fcmsleeper.service.SleepMonitorStarter.sync(requireContext()); render() }, ::showActions)
    }

    private fun bindPermissions() {
        val usage = UsageAccessChecker.isAllowed(requireContext()); val shizuku = shell.authorized(); val ready = usage && shizuku
        val card=requireView().findViewById<MaterialCardView>(R.id.permissionCard)
        val containerAttr=if(ready) com.google.android.material.R.attr.colorTertiaryContainer else com.google.android.material.R.attr.colorSecondaryContainer
        val onAttr=if(ready) com.google.android.material.R.attr.colorOnTertiaryContainer else com.google.android.material.R.attr.colorOnSecondaryContainer
        val container=MaterialColors.getColor(card,containerAttr); val on=MaterialColors.getColor(card,onAttr)
        card.setCardBackgroundColor(container)
        requireView().findViewById<TextView>(R.id.permissionTitle).apply{text=if(ready)"策略执行已就绪" else "需要完成授权";setTextColor(on)}
        requireView().findViewById<TextView>(R.id.permissionText).apply{text=listOfNotNull(
            if (!usage) "使用情况访问未授权，无法判断前台应用" else null,
            if (!shizuku) "Shizuku 未授权，无法执行 am kill" else null,
            if (ready) "按应用独立计时，仅执行 am kill，绝不 force-stop" else null
        ).joinToString("\n");setTextColor(on)}
        listOf(R.id.usageAction,R.id.shizukuAction).forEach{requireView().findViewById<com.google.android.material.button.MaterialButton>(it).setTextColor(on)}
        requireView().findViewById<View>(R.id.usageAction).visibility = if (usage) View.GONE else View.VISIBLE
        requireView().findViewById<View>(R.id.shizukuAction).visibility = if (shizuku) View.GONE else View.VISIBLE
    }

    private fun openEditor(group: PolicyGroup?) = startActivity(Intent(requireContext(), PolicyGroupEditorActivity::class.java).apply { group?.let { putExtra(PolicyGroupEditorActivity.EXTRA_GROUP_ID, it.id) } })

    private fun showActions(anchor: View, group: PolicyGroup) {
        val dialog=BottomSheetDialog(requireContext(),R.style.ThemeOverlay_Fcm_BottomSheet)
        val sheet=requireActivity().layoutInflater.inflate(R.layout.sheet_policy_group_actions,null)
        sheet.findViewById<TextView>(R.id.actionGroupName).text=group.name
        sheet.findViewById<TextView>(R.id.actionGroupMeta).text="${if(group.enabled)"已启用" else "已停用"}  ·  延时 ${group.delayMinutes} 分钟  ·  ${group.packages.size} 个应用"
        sheet.findViewById<View>(R.id.actionEdit).setOnClickListener{dialog.dismiss();openEditor(group)}
        sheet.findViewById<View>(R.id.actionRun).setOnClickListener{dialog.dismiss();confirmRun(group)}
        sheet.findViewById<View>(R.id.actionDelete).setOnClickListener{dialog.dismiss();confirmDelete(group)}
        dialog.setContentView(sheet)
        dialog.setOnShowListener {
            dialog.window?.let { window ->
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.navigationBarColor=MaterialColors.getColor(sheet,com.google.android.material.R.attr.colorSurface)
                if(android.os.Build.VERSION.SDK_INT>=29) window.isNavigationBarContrastEnforced=false
                WindowCompat.getInsetsController(window,window.decorView).isAppearanceLightNavigationBars=resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
            }
            ViewCompat.setOnApplyWindowInsetsListener(sheet.findViewById(R.id.actionSheetRoot)){v,insets->
                val bottom=insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                v.setPadding(v.paddingLeft,v.paddingTop,v.paddingRight,dp(24)+bottom)
                insets
            }
            ViewCompat.requestApplyInsets(sheet)
        }
        dialog.show()
    }


    private fun confirmDelete(group: PolicyGroup) {
        val dialog=MaterialAlertDialogBuilder(requireContext()).setTitle("删除“${group.name}”？")
            .setMessage("将永久删除该策略组，并取消该组全部待执行计时。此操作无法撤销；应用不会被结束。")
            .setNegativeButton("取消", null).setPositiveButton("永久删除") { _, _ -> repo.delete(group.id); com.huimaotech.fcmsleeper.service.SleepMonitorStarter.sync(requireContext()); render() }.show()
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)?.setTextColor(MaterialColors.getColor(dialog.listView ?: requireActivity().findViewById(android.R.id.content),com.google.android.material.R.attr.colorError))
    }

    private fun confirmRun(group: PolicyGroup) = MaterialAlertDialogBuilder(requireContext()).setTitle("立即执行“${group.name}”？")
        .setMessage("将逐个执行 am kill；当前前台应用、本应用和 GMS 会跳过。")
        .setNegativeButton("取消", null).setPositiveButton("确认执行") { _, _ -> runGroup(group) }.show()

    private fun runGroup(group: PolicyGroup) {
        if (!shell.authorized()) { bindPermissions(); Toast.makeText(requireContext(), "请先授权 Shizuku", Toast.LENGTH_LONG).show(); return }
        lifecycleScope.launch {
            val foreground = latestForeground(); var success = 0; var skipped = 0
            group.packages.forEach { pkg -> val result = killer.execute(pkg, foreground); when { result.success -> success++; !result.executed -> skipped++ }; EventLog(requireContext()).add("组 ${group.name}：$pkg ${result.reason}") }
            Toast.makeText(requireContext(), "已执行 $success 个，跳过 $skipped 个", Toast.LENGTH_LONG).show()
        }
    }

    private fun latestForeground(): String? {
        val now = System.currentTimeMillis(); val events = (requireContext().getSystemService(android.content.Context.USAGE_STATS_SERVICE) as android.app.usage.UsageStatsManager).queryEvents(now - 10_000, now)
        val event = android.app.usage.UsageEvents.Event(); var result: String? = null
        while (events.hasNextEvent()) { events.getNextEvent(event); if (event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED) result = event.packageName }
        return result
    }
}

private class GroupAdapter(val rows: List<PolicyGroup>, val open: (PolicyGroup) -> Unit, val toggle: (PolicyGroup, Boolean) -> Unit, val actions: (View, PolicyGroup) -> Unit) : RecyclerView.Adapter<GroupAdapter.Holder>() {
    class Holder(v: View) : RecyclerView.ViewHolder(v) { val name:TextView=v.findViewById(R.id.groupName);val delay:Chip=v.findViewById(R.id.groupDelay);val apps:Chip=v.findViewById(R.id.groupApps);val status:TextView=v.findViewById(R.id.groupStatus);val enabled:MaterialSwitch=v.findViewById(R.id.groupEnabled);val more:View=v.findViewById(R.id.groupMore) }
    override fun onCreateViewHolder(parent: ViewGroup, type: Int)=Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_policy_group,parent,false))
    override fun getItemCount()=rows.size
    override fun onBindViewHolder(h:Holder,p:Int){val g=rows[p];h.name.text=g.name;h.delay.text="延时 ${g.delayMinutes} 分钟";h.apps.text="${g.packages.size} 个应用";h.status.text="${if(g.enabled)"策略生效中" else "策略已暂停"} · ${g.delayMinutes} 分钟 · ${g.packages.size} 个应用";h.enabled.setOnCheckedChangeListener(null);h.enabled.isChecked=g.enabled;h.enabled.setOnCheckedChangeListener{_,v->toggle(g,v)};h.itemView.contentDescription="${g.name}，延时 ${g.delayMinutes} 分钟，${g.packages.size} 个应用，${if(g.enabled)"已启用" else "已停用"}";h.itemView.setOnClickListener{actions(it,g)};h.itemView.setOnLongClickListener{open(g);true};h.more.setOnClickListener{actions(it,g)}}
}
