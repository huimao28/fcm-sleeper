package com.huimaotech.fcmsleeper

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.DynamicColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.huimaotech.fcmsleeper.data.PolicyGroupRepository
import com.huimaotech.fcmsleeper.data.UsageAccessChecker
import com.huimaotech.fcmsleeper.policy.PolicyGroup
import com.huimaotech.fcmsleeper.service.SleepMonitorService
import java.util.UUID

class PolicyGroupEditorActivity : AppCompatActivity() {
    private val repo by lazy { PolicyGroupRepository(this) }
    private var groupId = ""
    private var selected = linkedSetOf<String>()
    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            selected = result.data?.getStringArrayListExtra(AppPickerActivity.EXTRA_SELECTED)?.toCollection(linkedSetOf()) ?: linkedSetOf()
            renderSelected()
        }
    }

    override fun onCreate(state: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this); enableEdgeToEdge(); super.onCreate(state); SystemBars.apply(this); setContentView(R.layout.activity_policy_group_editor)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.editorRoot)) { view, insets -> val bars=insets.getInsets(WindowInsetsCompat.Type.systemBars()); view.setPadding(bars.left,bars.top,bars.right,bars.bottom); insets }
        groupId = intent.getStringExtra(EXTRA_GROUP_ID).orEmpty()
        val existing = groupId.takeIf(String::isNotBlank)?.let(repo::find)
        if (groupId.isNotBlank() && existing == null) { finish(); return }
        setSupportActionBar(findViewById(R.id.editorToolbar)); supportActionBar?.setDisplayHomeAsUpEnabled(true); supportActionBar?.title=if(existing==null)"新建策略组" else "编辑策略组"
        findViewById<TextInputEditText>(R.id.groupNameInput).setText(existing?.name.orEmpty())
        findViewById<MaterialSwitch>(R.id.editorEnabled).isChecked=existing?.enabled ?: true
        val delays=mapOf(1 to R.id.delay1,5 to R.id.delay5,10 to R.id.delay10,30 to R.id.delay30)
        findViewById<ChipGroup>(R.id.delayChips).check(delays[existing?.delayMinutes ?: 5] ?: R.id.delay5)
        selected = existing?.packages?.toCollection(linkedSetOf()) ?: linkedSetOf(); renderSelected()
        findViewById<android.view.View>(R.id.pickApps).setOnClickListener { picker.launch(Intent(this,AppPickerActivity::class.java).putExtra(AppPickerActivity.EXTRA_GROUP_ID,groupId).putStringArrayListExtra(AppPickerActivity.EXTRA_SELECTED,ArrayList(selected))) }
        findViewById<android.view.View>(R.id.saveGroup).setOnClickListener {
            val name=findViewById<TextInputEditText>(R.id.groupNameInput).text?.toString()?.trim().orEmpty()
            if(name.isBlank()){findViewById<TextInputLayout>(R.id.nameLayout).error="请输入策略组名称";return@setOnClickListener}
            val delay=delays.entries.firstOrNull{it.value==findViewById<ChipGroup>(R.id.delayChips).checkedChipId}?.key ?: 5
            val group=PolicyGroup(groupId.ifBlank{UUID.randomUUID().toString()},name,delay,findViewById<MaterialSwitch>(R.id.editorEnabled).isChecked,selected)
            if(repo.save(group)){ if(group.enabled && UsageAccessChecker.isAllowed(this)) ContextCompat.startForegroundService(this,Intent(this,SleepMonitorService::class.java)); setResult(RESULT_OK); finish() }
            else Toast.makeText(this,"保存失败：应用可能已属于其他策略组",Toast.LENGTH_LONG).show()
        }
    }
    private fun renderSelected(){findViewById<TextView>(R.id.selectedTitle).text="已选应用 · ${selected.size}"; findViewById<TextView>(R.id.selectedPreview).text=selected.sorted().joinToString("\n").ifBlank{"尚未选择应用"}}
    override fun onSupportNavigateUp():Boolean{finish();return true}
    companion object{const val EXTRA_GROUP_ID="group_id"}
}
