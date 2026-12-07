package com.huimaotech.fcmsleeper

import android.app.Activity
import android.graphics.Color
import android.os.Build
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import com.google.android.material.color.MaterialColors

/** Applies one dynamic Material surface across bottom content and the gesture/navigation area. */
object SystemBars {
    fun apply(activity: Activity) {
        val surface = MaterialColors.getColor(activity, com.google.android.material.R.attr.colorSurfaceContainer, Color.BLACK)
        activity.window.navigationBarColor = surface
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) activity.window.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).isAppearanceLightNavigationBars =
            ColorUtils.calculateLuminance(surface) > 0.5
    }
}
