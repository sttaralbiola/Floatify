package com.example.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class AppCatalogRepository(private val context: Context) {

    private val iconCache = ConcurrentHashMap<String, Bitmap>()

    suspend fun loadLaunchableApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val myPkg = context.packageName
        val seen = HashSet<String>()
        val result = ArrayList<InstalledAppInfo>(resolveInfos.size)

        for (ri in resolveInfos) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (pkg == myPkg || !seen.add(pkg)) continue

            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            val isSystem = (ai.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val icon = iconCache[pkg] ?: runCatching {
                drawableToBitmap(ri.loadIcon(pm), 128)
            }.getOrNull()?.also { iconCache[pkg] = it }

            result.add(
                InstalledAppInfo(
                    packageName = pkg,
                    activityName = ai.name,
                    label = label,
                    isSystemApp = isSystem,
                    iconBitmap = icon
                )
            )
        }
        result.sortBy { it.label.lowercase() }
        result
    }

    fun getCachedIcon(packageName: String): Bitmap? {
        iconCache[packageName]?.let { return it }
        return runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable, 128).also { iconCache[packageName] = it }
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable, targetSize: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            return if (src.width > targetSize || src.height > targetSize) {
                Bitmap.createScaledBitmap(src, targetSize, targetSize, true)
            } else {
                src
            }
        }
        val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else targetSize
        val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else targetSize
        val scaledW = width.coerceAtMost(targetSize)
        val scaledH = height.coerceAtMost(targetSize)
        val bitmap = Bitmap.createBitmap(scaledW, scaledH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
