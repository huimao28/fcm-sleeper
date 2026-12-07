package com.huimaotech.fcmsleeper

import com.google.android.material.navigation.NavigationBarView

object PrimaryNavigation {
 fun bind(host: MainActivity, bar: NavigationBarView) {
  bar.elevation=host.resources.displayMetrics.density*12f;bar.bringToFront()
  bar.setOnItemSelectedListener { host.select(it.itemId); true }
  bar.setOnItemReselectedListener { }
 }
}
