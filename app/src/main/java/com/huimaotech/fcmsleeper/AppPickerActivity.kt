package com.huimaotech.fcmsleeper

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.color.DynamicColors
import com.google.android.material.textfield.TextInputEditText
import com.huimaotech.fcmsleeper.data.*
import com.huimaotech.fcmsleeper.policy.PolicyGroup
import kotlinx.coroutines.launch

class AppPickerActivity : AppCompatActivity() {
 private val repo by lazy{PolicyGroupRepository(this)}; private val appRepo by lazy{AppRepository(this)}; private val shell=ShizukuShell()
 private var all=listOf<ManagedApp>(); private var shown=listOf<ManagedApp>(); private var query=""; private var filter=R.id.filterAll
 private var chinaOnly=false; private var showSystem=false; private var showNonFcm=false
 private var selected=linkedSetOf<String>(); private var owners=mapOf<String,PolicyGroup>(); private lateinit var list:RecyclerView
 private val pickerAdapter by lazy { PickerAdapter(owners,{selected.contains(it)}){pkg,on->if(on)selected.add(pkg)else selected.remove(pkg);render()} }
 override fun onCreate(state:Bundle?){DynamicColors.applyToActivityIfAvailable(this);enableEdgeToEdge();super.onCreate(state);setContentView(R.layout.activity_app_picker)
  SystemBars.apply(this)
  ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.pickerRoot)){v,i->val b=i.getInsets(WindowInsetsCompat.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);i}
  setSupportActionBar(findViewById(R.id.pickerToolbar));supportActionBar?.setDisplayHomeAsUpEnabled(true)
  val groupId=intent.getStringExtra(EXTRA_GROUP_ID).orEmpty();owners=repo.ownerMap(groupId);selected=intent.getStringArrayListExtra(EXTRA_SELECTED)?.toCollection(linkedSetOf())?:linkedSetOf()
  list=findViewById(R.id.pickerList);list.layoutManager=LinearLayoutManager(this);list.adapter=pickerAdapter
  findViewById<com.google.android.material.chip.ChipGroup>(R.id.pickerFilters).setOnCheckedStateChangeListener{_,ids->filter=ids.firstOrNull()?:R.id.filterAll;filter(query)}
  findViewById<com.google.android.material.chip.Chip>(R.id.filterChina).setOnCheckedChangeListener{_,v->chinaOnly=v;filter(query)}
  findViewById<com.google.android.material.chip.Chip>(R.id.filterSystem).setOnCheckedChangeListener{_,v->showSystem=v;filter(query)}
  findViewById<com.google.android.material.chip.Chip>(R.id.filterNonFcm).setOnCheckedChangeListener{_,v->showNonFcm=v;filter(query)}
  findViewById<TextInputEditText>(R.id.pickerSearch).addTextChangedListener(object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){};override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){query=s.toString();filter(query)};override fun afterTextChanged(e:Editable?){}})
  findViewById<View>(R.id.selectFiltered).setOnClickListener{shown.filter{it.packageName !in owners}.forEach{selected.add(it.packageName)};render()};findViewById<View>(R.id.clearSelection).setOnClickListener{selected.clear();render()}
  findViewById<View>(R.id.confirmSelection).setOnClickListener{setResult(RESULT_OK,Intent().putStringArrayListExtra(EXTRA_SELECTED,ArrayList(selected)));finish()};load()
 }
 private fun load(){lifecycleScope.launch{val cached=AppCatalogCache.current();if(cached.isNotEmpty()){all=cached;filter("");return@launch};var d=FcmDiscovery(emptySet(),emptySet());if(shell.authorized())shell.queryFcmPackages().onSuccess{d=it};all=appRepo.load(d).apps;filter("")}}
 private fun filter(q:String){shown=all.filter{
  (showSystem||!it.isSystem) && (showNonFcm||it.fcmSupported) && (!chinaOnly||it.isLikelyChinese) &&
   (q.isBlank()||it.label.contains(q,true)||it.packageName.contains(q,true))&&when(filter){R.id.filterSelected->it.packageName in selected;R.id.filterUngrouped->it.packageName !in owners;R.id.filterGrouped->it.packageName in owners;else->true}
 }.sortedWith(compareByDescending<ManagedApp>{it.packageName in selected}.thenBy{it.label.lowercase()});render()}
 private fun render(){pickerAdapter.submitList(shown.toList());pickerAdapter.notifySelectionChanged();findViewById<TextView>(R.id.pickerCount).text="已选 ${selected.size}"}
 override fun onSupportNavigateUp():Boolean{finish();return true}
 companion object{const val EXTRA_GROUP_ID="group_id";const val EXTRA_SELECTED="selected_packages"}
}
private class PickerAdapter(private val owners:Map<String,PolicyGroup>,private val selected:(String)->Boolean,private val change:(String,Boolean)->Unit):ListAdapter<ManagedApp,PickerAdapter.H>(DIFF){
 class H(v:View):RecyclerView.ViewHolder(v){val icon:ImageView=v.findViewById(R.id.pickerIcon);val name:TextView=v.findViewById(R.id.pickerName);val pkg:TextView=v.findViewById(R.id.pickerPackage);val owner:TextView=v.findViewById(R.id.pickerOwner);val check:MaterialCheckBox=v.findViewById(R.id.pickerCheck)}
 override fun onCreateViewHolder(p:ViewGroup,t:Int)=H(LayoutInflater.from(p.context).inflate(R.layout.item_app_picker,p,false))
 override fun onBindViewHolder(h:H,p:Int){val a=getItem(p);val occupied=owners[a.packageName];AppIconLoader.load(h.icon,a.packageName);h.name.text=a.label;h.pkg.text=a.packageName;h.owner.text=occupied?.let{"已属于“${it.name}”，不可选择"}?:if(a.fcmSupported)"支持 FCM" else "未检测到 FCM";h.owner.alpha=if(occupied==null)1f else .7f;h.check.setOnCheckedChangeListener(null);h.check.isChecked=selected(a.packageName);h.check.isEnabled=occupied==null;h.itemView.isEnabled=occupied==null;h.itemView.alpha=if(occupied==null)1f else .55f;h.check.setOnCheckedChangeListener{_,v->change(a.packageName,v)};h.itemView.setOnClickListener{if(occupied==null)change(a.packageName,!selected(a.packageName))}}
 override fun onViewRecycled(h:H){AppIconLoader.clear(h.icon);super.onViewRecycled(h)}
 fun notifySelectionChanged()=notifyItemRangeChanged(0,itemCount,"selection")
 companion object{val DIFF=object:DiffUtil.ItemCallback<ManagedApp>(){override fun areItemsTheSame(a:ManagedApp,b:ManagedApp)=a.packageName==b.packageName;override fun areContentsTheSame(a:ManagedApp,b:ManagedApp)=a==b}}
}
