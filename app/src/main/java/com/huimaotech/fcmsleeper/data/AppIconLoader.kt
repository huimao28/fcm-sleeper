package com.huimaotech.fcmsleeper.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.WeakHashMap

/**
 * Process-wide, byte-bounded app icon cache. PackageManager drawables are converted to small
 * software bitmaps off the main thread and are never retained by the app catalog.
 */
object AppIconLoader {
    private const val ICON_PX = 96
    private const val MAX_ENTRIES = 64
    private const val MAX_BYTES = 8 * 1024 * 1024
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = WeakHashMap<ImageView, Job>()
    private val cache = object : LruCache<String, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    @Synchronized private fun cached(key: String): Bitmap? = cache.get(key)
    @Synchronized private fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
        while (cache.snapshot().size > MAX_ENTRIES) cache.remove(cache.snapshot().keys.first())
    }

    fun load(view: ImageView, packageName: String, @DrawableRes placeholder: Int = android.R.drawable.sym_def_app_icon) {
        jobs.remove(view)?.cancel()
        view.tag = packageName
        cached(packageName)?.let { view.setImageBitmap(it); return }
        view.setImageResource(placeholder)
        val appContext = view.context.applicationContext
        jobs[view] = scope.launch {
            val bitmap = runCatching { loadBitmap(appContext, packageName) }.getOrNull()
            if (bitmap != null) put(packageName, bitmap)
            withContext(Dispatchers.Main.immediate) {
                if (view.tag == packageName && bitmap != null) view.setImageBitmap(bitmap)
                synchronized(jobs) { jobs.remove(view) }
            }
        }
    }

    fun clear(view: ImageView) {
        jobs.remove(view)?.cancel()
        view.tag = null
        view.setImageDrawable(null)
    }

    suspend fun bitmap(context: Context, packageName: String): Bitmap? = withContext(Dispatchers.IO) {
        cached(packageName) ?: runCatching { loadBitmap(context.applicationContext, packageName) }.getOrNull()?.also { put(packageName, it) }
    }

    @Suppress("DEPRECATION")
    private fun loadBitmap(context: Context, packageName: String): Bitmap {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        return drawable.toScaledBitmap(ICON_PX)
    }

    private fun Drawable.toScaledBitmap(size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val old = bounds
        setBounds(0, 0, size, size)
        draw(canvas)
        bounds = old
        return bitmap
    }

    @Synchronized fun cachedBytes(): Int = cache.size()
    @Synchronized fun cachedCount(): Int = cache.snapshot().size
}
