package com.huimaotech.fcmsleeper

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.commitNow
import com.google.android.material.color.DynamicColors
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.navigation.NavigationBarView

class MainActivity : AppCompatActivity() {
 companion object {
  const val EXTRA_DESTINATION = "com.huimaotech.fcmsleeper.extra.DESTINATION"
  const val DEST_HOME = "home"; const val DEST_MONITOR = "monitor"; const val DEST_GROUPS = "groups"; const val DEST_SETTINGS = "settings"
 }
 private lateinit var toolbar: com.google.android.material.appbar.MaterialToolbar
 private lateinit var bottom: NavigationBarView
 private var selected = R.id.nav_home
 private var homeCount:Int? = null

 override fun onCreate(state: Bundle?) {
  DynamicColors.applyToActivityIfAvailable(this); enableEdgeToEdge(); super.onCreate(state); SystemBars.apply(this)
  setContentView(R.layout.activity_main); toolbar=findViewById(R.id.toolBar); bottom=findViewById(R.id.bottomNavigation); setSupportActionBar(toolbar)
  applyInsets(); PrimaryNavigation.bind(this,bottom)
  selected = state?.getInt("selected") ?: destinationId(intent.getStringExtra(EXTRA_DESTINATION))
  if(state==null) select(selected,false) else { selected=destinationId(tagToDestination(supportFragmentManager.primaryNavigationFragment?.tag)); updateChrome() }
  bottom.selectedItemId=selected
  findViewById<FloatingActionButton>(R.id.floatingActionBtn).setOnClickListener { (current() as? HomeFragment)?.openDiagnostics() }
  findViewById<ExtendedFloatingActionButton>(R.id.addGroup).setOnClickListener { (current() as? PolicyGroupsFragment)?.openNewGroup() }
  com.huimaotech.fcmsleeper.service.SleepMonitorStarter.sync(this)
 }
 private fun applyInsets(){val root=findViewById<View>(R.id.coordinatorLayout);val appBar=findViewById<View>(R.id.appBarLayout);val content=findViewById<View>(R.id.primaryContent);val toolbarBase=dp(64);val navBase=dp(80);ViewCompat.setOnApplyWindowInsetsListener(root){_,i->val b=i.getInsets(WindowInsetsCompat.Type.systemBars());appBar.setPadding(b.left,0,b.right,0);toolbar.setPadding(toolbar.paddingLeft,b.top,toolbar.paddingRight,toolbar.paddingBottom);toolbar.updateLayoutParams<ViewGroup.LayoutParams>{height=toolbarBase+b.top};bottom.setPadding(0,0,0,b.bottom);bottom.updateLayoutParams<ViewGroup.LayoutParams>{height=navBase+b.bottom};content.updateLayoutParams<ViewGroup.MarginLayoutParams>{bottomMargin=navBase+b.bottom};listOf(R.id.floatingActionBtn,R.id.addGroup).forEach{id->findViewById<View>(id).updateLayoutParams<ViewGroup.MarginLayoutParams>{rightMargin=dp(16)+b.right;bottomMargin=navBase+dp(16)+b.bottom}};i}}
 fun select(id:Int, animate:Boolean=true){if(id==selected && current()!=null)return;val tag=tag(id);val fm=supportFragmentManager;val old=current();val next=fm.findFragmentByTag(tag)?:create(id);fm.commitNow { if(animate)setCustomAnimations(R.anim.primary_fade_in,R.anim.primary_fade_out);old?.let(::hide);if(next.isAdded)show(next) else add(R.id.primaryContent,next,tag);setPrimaryNavigationFragment(next);setMaxLifecycle(next,androidx.lifecycle.Lifecycle.State.RESUMED);old?.let{setMaxLifecycle(it,androidx.lifecycle.Lifecycle.State.STARTED)}};selected=id;updateChrome();invalidateOptionsMenu() }
 private fun current()=supportFragmentManager.primaryNavigationFragment
 private fun create(id:Int):Fragment=when(id){R.id.nav_monitor->MonitorFragment();R.id.nav_groups->PolicyGroupsFragment();R.id.nav_settings->SettingsFragment();else->HomeFragment()}
 private fun tag(id:Int)=when(id){R.id.nav_monitor->DEST_MONITOR;R.id.nav_groups->DEST_GROUPS;R.id.nav_settings->DEST_SETTINGS;else->DEST_HOME}
 private fun tagToDestination(tag:String?)=tag?:DEST_HOME
 private fun destinationId(d:String?)=when(d){DEST_MONITOR->R.id.nav_monitor;DEST_GROUPS->R.id.nav_groups;DEST_SETTINGS->R.id.nav_settings;else->R.id.nav_home}
 private fun updateChrome(){val home=selected==R.id.nav_home;findViewById<View>(R.id.floatingActionBtn).visibility=if(home)View.VISIBLE else View.GONE;findViewById<View>(R.id.addGroup).visibility=if(selected==R.id.nav_groups)View.VISIBLE else View.GONE;supportActionBar?.title=when(selected){R.id.nav_monitor->"监控";R.id.nav_groups->"策略组";R.id.nav_settings->"设置";else->homeTitle()};supportActionBar?.subtitle=when(selected){R.id.nav_monitor->"独立倒计时 · 15 秒同步状态";else->null}}
 private fun homeTitle()=homeCount?.let{"${getString(R.string.app_name)} ($it)"}?:getString(R.string.app_name)
 fun updateHomeCount(count:Int){homeCount=count;if(selected==R.id.nav_home){supportActionBar?.title=homeTitle();supportActionBar?.subtitle=null}}
 override fun onCreateOptionsMenu(menu:Menu):Boolean=(current() as? HomeFragment)?.createMenu(menu)?:true
 override fun onOptionsItemSelected(item:MenuItem)=((current() as? HomeFragment)?.selectMenu(item)==true)||super.onOptionsItemSelected(item)
 override fun onNewIntent(value:Intent){super.onNewIntent(value);intent=value;val id=destinationId(value.getStringExtra(EXTRA_DESTINATION));bottom.selectedItemId=id;select(id)}
 override fun onSaveInstanceState(out:Bundle){out.putInt("selected",selected);super.onSaveInstanceState(out)}
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}
