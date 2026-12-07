package com.huimaotech.fcmsleeper

import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.appcompat.widget.SearchView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.*
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.huimaotech.fcmsleeper.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

open class HomeFragment:Fragment(R.layout.fragment_main){
 private lateinit var list:RecyclerView;private lateinit var refresh:SwipeRefreshLayout
 private val repo by lazy{AppRepository(requireContext())};private val shell=ShizukuShell();private var all=listOf<ManagedApp>();private var query="";private var system=false;private var unsupported=false;private var china=false;private var loadJob:Job?=null
 private val adapter=AppAdapter{a->startActivity(Intent(requireContext(),PushDetailActivity::class.java).putExtra(PushDetailActivity.EXTRA_PACKAGE,a.packageName).putExtra(PushDetailActivity.EXTRA_LABEL,a.label).putExtra(PushDetailActivity.EXTRA_FCM_SUPPORTED,a.fcmSupported).putExtra(PushDetailActivity.EXTRA_FCM_REGISTERED,a.fcmRegistered))}
 override fun onViewCreated(v:View,s:Bundle?){list=v.findViewById(R.id.recyclerView);refresh=v.findViewById(R.id.swipeRefresh);val width=resources.displayMetrics.widthPixels/resources.displayMetrics.density;val large=(resources.configuration.screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK)>=Configuration.SCREENLAYOUT_SIZE_LARGE;list.layoutManager=if(large||width>=600)GridLayoutManager(requireContext(),(width/360).toInt().coerceAtLeast(2))else LinearLayoutManager(requireContext());list.adapter=adapter;list.setHasFixedSize(true);refresh.setOnRefreshListener{load(true)};load()}
 private fun load(force:Boolean=false){if(loadJob?.isActive==true){refresh.isRefreshing=false;return};val first=all.isEmpty();if(!first)refresh.isRefreshing=true;loadJob=viewLifecycleOwner.lifecycleScope.launch{try{var discovery=FcmDiscovery(emptySet(),emptySet());var warning:String?=null;if(shell.authorized())shell.queryFcmPackages().onSuccess{discovery=it}.onFailure{warning="Shizuku FCM 服务发现失败：${it.message?:"未知错误"}；已显示本地 receiver 结果"}else warning=if(shell.available())"Shizuku 未授权；已显示本地 receiver 结果" else "Shizuku 未运行；已显示本地 receiver 结果";val result=repo.load(discovery,force);all=result.apps;render();(result.error?:warning)?.let{EventLog(requireContext()).add(it);Toast.makeText(requireContext(),it,Toast.LENGTH_LONG).show()}}catch(e:Throwable){if(isAdded)Toast.makeText(requireContext(),"刷新失败：${e.message?:e.javaClass.simpleName}",Toast.LENGTH_LONG).show()}finally{refresh.isRefreshing=false}}}
 private fun render(){val shown=all.filter{(system||!it.isSystem)&&(unsupported||it.fcmSupported)&&(!china||it.isLikelyChinese)&&(query.isBlank()||it.label.contains(query,true)||it.packageName.contains(query,true))};adapter.submitList(shown);(activity as? MainActivity)?.updateHomeCount(shown.size)}
 fun createMenu(menu:Menu):Boolean{requireActivity().menuInflater.inflate(R.menu.activity_main_toolbar,menu);(menu.findItem(R.id.search).actionView as SearchView).apply{queryHint="搜索应用或包名";setQuery(query,false);setOnQueryTextListener(object:SearchView.OnQueryTextListener{override fun onQueryTextSubmit(t:String?)=true.also{this@HomeFragment.query=t.orEmpty();render()};override fun onQueryTextChange(t:String?)=true.also{this@HomeFragment.query=t.orEmpty();render()}})};menu.add("仅中国应用").setCheckable(true).isChecked=china;return true}
 fun selectMenu(item:MenuItem):Boolean{when(item.itemId){R.id.HideSystemApp->{system=!system;item.isChecked=system;render()};R.id.ShowUnsupportedApp->{unsupported=!unsupported;item.isChecked=unsupported;render()};R.id.policyGroups->{(activity as? MainActivity)?.select(R.id.nav_groups)};R.id.help->showLog();else->if(item.title=="仅中国应用"){china=!china;item.isChecked=china;render()}else return false};return true}
 fun openDiagnostics(){runCatching{startActivity(Intent().setComponent(ComponentName("com.google.android.gms","com.google.android.gms.gcm.GcmDiagnostics")))}.onFailure{Toast.makeText(requireContext(),"此设备的 GMS 诊断 Activity 不可用",Toast.LENGTH_LONG).show()}}
 private fun showLog(){com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext()).setTitle("事件日志").setMessage(EventLog(requireContext()).rows().joinToString("\n").ifBlank{"暂无事件"}).setPositiveButton("关闭",null).show()}
 override fun onDestroyView(){list.animate().cancel();super.onDestroyView()}
}
class MainFragment:HomeFragment()

class AppAdapter(private val open:(ManagedApp)->Unit):androidx.recyclerview.widget.ListAdapter<ManagedApp,AppAdapter.H>(DIFF){class H(v:View):RecyclerView.ViewHolder(v){val icon:ImageView=v.findViewById(R.id.appIcon);val name:TextView=v.findViewById(R.id.appName);val pkg:TextView=v.findViewById(R.id.packageName);val fcm:ImageView=v.findViewById(R.id.fcmIcon)};init{setHasStableIds(true)};override fun getItemId(p:Int)=getItem(p).packageName.hashCode().toLong();override fun onCreateViewHolder(p:ViewGroup,t:Int)=H(LayoutInflater.from(p.context).inflate(R.layout.applist_item,p,false));override fun onBindViewHolder(h:H,p:Int){val a=getItem(p);AppIconLoader.load(h.icon,a.packageName);h.name.text=a.label;h.pkg.text=a.packageName;h.fcm.visibility=if(a.fcmSupported)View.VISIBLE else View.INVISIBLE;h.itemView.setOnClickListener{open(a)}};override fun onViewRecycled(h:H){AppIconLoader.clear(h.icon);super.onViewRecycled(h)};companion object{val DIFF=object:DiffUtil.ItemCallback<ManagedApp>(){override fun areItemsTheSame(a:ManagedApp,b:ManagedApp)=a.packageName==b.packageName;override fun areContentsTheSame(a:ManagedApp,b:ManagedApp)=a==b}}}
