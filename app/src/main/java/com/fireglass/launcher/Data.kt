package com.fireglass.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(
    val label: String,
    val pkg: String,
    val component: ComponentName,
    val tv: Boolean
)

/** Finds launchable apps. Runs on a background thread, no service involved. */
class AppRepository(private val ctx: Context) {
    private val pm = ctx.packageManager

    // Add package names here to hide apps from the launcher.
    private val hidden = setOf<String>()

    fun load(): List<AppEntry> {
        val out = LinkedHashMap<String, AppEntry>()

        fun scan(category: String, tv: Boolean) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (ri in pm.queryIntentActivities(query, 0)) {
                val ai = ri.activityInfo ?: continue
                val pkg = ai.packageName
                if (pkg == ctx.packageName || pkg in hidden || out.containsKey(pkg)) continue
                out[pkg] = AppEntry(
                    label = ri.loadLabel(pm).toString(),
                    pkg = pkg,
                    component = ComponentName(pkg, ai.name),
                    tv = tv
                )
            }
        }

        scan(Intent.CATEGORY_LEANBACK_LAUNCHER, tv = true)   // real TV apps first
        scan(Intent.CATEGORY_LAUNCHER, tv = false)           // sideloaded games / phone apps
        return out.values.sortedBy { it.label.lowercase() }
    }
}

/** Small in-memory icon cache. Cleared when Android reports memory pressure. */
object IconCache {
    private const val PX = 176
    private val cache = LruCache<String, ImageBitmap>(40)

    fun peek(pkg: String): ImageBitmap? = cache.get(pkg)

    fun load(ctx: Context, e: AppEntry): ImageBitmap? {
        cache.get(e.pkg)?.let { return it }
        val drawable = runCatching { ctx.packageManager.getActivityIcon(e.component) }.getOrNull()
            ?: return null
        val bmp = runCatching { drawable.toBitmap(PX, PX, Bitmap.Config.ARGB_8888).asImageBitmap() }
            .getOrNull() ?: return null
        cache.put(e.pkg, bmp)
        return bmp
    }

    fun clear() = cache.evictAll()
}
