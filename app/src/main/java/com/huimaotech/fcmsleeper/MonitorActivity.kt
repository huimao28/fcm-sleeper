package com.huimaotech.fcmsleeper

import android.content.Intent
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.*
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.huimaotech.fcmsleeper.data.*
import kotlinx.coroutines.*

class MonitorFragment:Fragment(R.layout.fragment_monitor){
 private val groups by lazy{PolicyGroupRepository(requireContext())};private val shell=ShizukuShell();private var refreshJob:Job?=null;private lateinit var adapter:MonitorAdapter
 override fun onViewCreated(v:View,s:Bundle?){v.findViewById<RecyclerView>(R.id.monitorList).apply{layoutManager=LinearLayoutManager(requireContext());adapter=MonitorAdapter({viewLifecycleOwner.lifecycleScope.launch{refresh()}},{startActivity(Intent(requireContext(),AppDetailActivity::class.java).putExtra(AppDetailActivity.EXTRA_PACKAGE,it.packageName).putExtra(AppDetailActivity.EXTRA_LABEL,it.label))}).also{this@MonitorFragment.adapter=it}}}
 override fun onResume(){super.onResume();refreshJob?.cancel();refreshJob=viewLifecycleOwner.lifecycleScope.launch{while(isActive){refresh();delay(15_000)}}}
 override fun onPause(){refreshJob?.cancel();refreshJob=null;if(::adapter.isInitialized)adapter.stopTickers();super.onPause()}
 private suspend fun refresh(){val active=groups.groups().filter{it.enabled}.flatMap{g->g.packages.map{it to g}}.toMap();val available=shell.authorized();val processes=if(available)shell.queryPackageStates(active.keys).getOrDefault(emptyMap())else emptyMap();val cache=AppCatalogCache.current().associateBy{it.packageName};val rows=active.map{(pkg,g)->val pending=MonitorRuntimeStore.pending(pkg);MonitorRow(pkg,cache[pkg]?.label?:runCatching{requireContext().packageManager.getApplicationLabel(requireContext().packageManager.getApplicationInfo(pkg,0)).toString()}.getOrDefault(pkg),g.name,g.delayMinutes,MonitorStateMapper.map(MonitorRuntimeStore.foregroundPackage==pkg,pending?.dueAt,processes[pkg],available),pending?.dueAt)}.sortedBy{it.label.lowercase()};view?.findViewById<View>(R.id.monitorEmpty)?.visibility=if(rows.isEmpty())View.VISIBLE else View.GONE;adapter.submitList(rows)}
}
class MonitorAdapter(private val refresh:()->Unit,private val open:(MonitorRow)->Unit):androidx.recyclerview.widget.ListAdapter<MonitorRow,MonitorAdapter.H>(DIFF){
 init { setHasStableIds(true) }
 override fun getItemId(position:Int)=getItem(position).packageName.hashCode().toLong()
 private val attached=mutableSetOf<H>();private val refreshed=mutableSetOf<String>()
 class H(v:View):RecyclerView.ViewHolder(v){val icon:ImageView=v.findViewById(R.id.monitorIcon);val name:TextView=v.findViewById(R.id.monitorName);val status:TextView=v.findViewById(R.id.monitorStatus);val meta:TextView=v.findViewById(R.id.monitorMeta);val timer:FrameLayout=v.findViewById(R.id.monitorTimer);val timerText:TextView=v.findViewById(R.id.monitorTimerText);val progress:CircularProgressIndicator=v.findViewById(R.id.monitorProgress)}
 override fun onCreateViewHolder(p:ViewGroup,t:Int)=H(LayoutInflater.from(p.context).inflate(R.layout.item_monitor,p,false))
 override fun onBindViewHolder(h:H,p:Int){val r=getItem(p);AppIconLoader.load(h.icon,r.packageName);h.name.text=r.label;h.status.text=when(r.state){MonitorState.FOREGROUND->"前台";MonitorState.PENDING->"后台等待休眠";MonitorState.RUNNING->"进程运行";MonitorState.SLEEPING->"无进程 / 已休眠";MonitorState.STOPPED_ERROR->"stopped=true 异常";MonitorState.SHIZUKU_UNAVAILABLE->"Shizuku 不可用"};h.meta.text="${r.groupName} · 延时 ${r.delayMinutes} 分钟";bindTimer(h,r,System.currentTimeMillis());h.itemView.contentDescription="${r.label}，${h.status.text}，${h.meta.text}";h.itemView.setOnClickListener{open(r)}}
 override fun onViewAttachedToWindow(h:H){super.onViewAttachedToWindow(h);attached.add(h);startTicker(h)}
 override fun onViewDetachedFromWindow(h:H){stopTicker(h);attached.remove(h);super.onViewDetachedFromWindow(h)}
 override fun onViewRecycled(h:H){stopTicker(h);attached.remove(h);AppIconLoader.clear(h.icon);super.onViewRecycled(h)}
 fun stopTickers(){attached.toList().forEach(::stopTicker);attached.clear()}
 private fun stopTicker(h:H){(h.itemView.getTag(R.id.monitorTimer) as? Runnable)?.let(h.itemView::removeCallbacks);h.itemView.setTag(R.id.monitorTimer,null)}
 private fun startTicker(h:H){stopTicker(h);val ticker=object:Runnable{override fun run(){val pos=h.bindingAdapterPosition;if(pos==RecyclerView.NO_POSITION)return;val row=getItem(pos);val time=System.currentTimeMillis();bindTimer(h,row,time);if(row.state==MonitorState.PENDING&&row.dueAt!=null&&time>=row.dueAt&&refreshed.add(row.packageName)){refresh();return};h.itemView.postDelayed(this,1000)}};h.itemView.setTag(R.id.monitorTimer,ticker);h.itemView.post(ticker)}
 companion object{private val DIFF=object:DiffUtil.ItemCallback<MonitorRow>(){override fun areItemsTheSame(a:MonitorRow,b:MonitorRow)=a.packageName==b.packageName;override fun areContentsTheSame(a:MonitorRow,b:MonitorRow)=a==b}}
 private fun bindTimer(h:H,r:MonitorRow,time:Long){
  when(r.state){
   MonitorState.PENDING->{val due=r.dueAt?:time;val total=(r.delayMinutes*60_000L).coerceAtLeast(1);val left=(due-time).coerceIn(0,total);h.timerText.text=MonitorStateMapper.remainingText(due,time);h.progress.setProgressCompat(((left*100)/total).toInt(),true);h.timer.contentDescription="休眠倒计时 ${h.timerText.text}"}
   MonitorState.FOREGROUND->{h.timerText.text="前台";h.progress.setProgressCompat(100,false);h.timer.contentDescription="当前前台，不计时"}
   MonitorState.SLEEPING->{h.timerText.text="✓";h.progress.setProgressCompat(100,false);h.timer.contentDescription="已休眠"}
   else->{h.timerText.text="—";h.progress.setProgressCompat(0,false);h.timer.contentDescription=h.status.text}
  }
 }
}
