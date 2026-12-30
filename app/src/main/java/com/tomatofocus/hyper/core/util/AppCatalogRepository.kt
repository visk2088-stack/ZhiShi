package com.tomatofocus.hyper.core.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.icu.text.Transliterator
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val sortKey: String,
    val sectionLetter: String,
    val isSystem: Boolean,
    val isRecommendedStudy: Boolean,
)

@Singleton
class AppCatalogRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val pm: PackageManager = context.packageManager
    private val iconCache = LruCache<String, ImageBitmap>(180)
    private val labelCache = LruCache<String, String>(240)
    private val transliterator: Transliterator? = runCatching {
        Transliterator.getInstance("Han-Latin; Latin-ASCII")
    }.getOrNull()

    private val recommendedKeywords = listOf(
        "词", "单词", "墨墨", "百词斩", "扇贝", "英语", "学习", "笔记", "阅读", "微信读书",
        "kindle", "anki", "notion", "obsidian", "wps", "office", "pdf", "文档", "翻译",
        "有道", "欧路", "b站", "bilibili", "慕课", "网课", "学堂", "得到", "知乎", "作业",
        "题", "计算器", "calculator", "notes", "便签", "森林", "forest", "todo", "滴答",
        "chatgpt", "claude", "gemini", "豆包", "deepseek", "kimi",
    )

    suspend fun loadLaunchableApps(excludePackage: String = context.packageName): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            val seen = HashSet<String>()
            resolved.mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == excludePackage || !seen.add(pkg)) return@mapNotNull null
                val label = info.loadLabel(pm).toString().ifBlank { pkg }
                labelCache.put(pkg, label)
                val appFlags = info.activityInfo.applicationInfo.flags
                val isSystem = (appFlags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                val sortKey = computeSortKey(label)
                val letter = sortKey.firstOrNull()?.uppercaseChar()?.let {
                    if (it in 'A'..'Z') it.toString() else "#"
                } ?: "#"
                val lowerLabel = label.lowercase(Locale.ROOT)
                val lowerPkg = pkg.lowercase(Locale.ROOT)
                val isStudy = recommendedKeywords.any { lowerLabel.contains(it) || lowerPkg.contains(it) }
                InstalledAppInfo(
                    packageName = pkg,
                    label = label,
                    sortKey = sortKey,
                    sectionLetter = letter,
                    isSystem = isSystem,
                    isRecommendedStudy = isStudy,
                )
            }.sortedWith(compareBy({ if (it.sectionLetter == "#") "ZZ" else it.sectionLetter }, { it.sortKey }, { it.label }))
        }

    fun getAppLabel(packageName: String, fallback: String = packageName): String {
        if (packageName == "__SCREEN_OFF__") return "息屏"
        labelCache.get(packageName)?.let { return it }
        return runCatching {
            val ai = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(ai).toString().also { labelCache.put(packageName, it) }
        }.getOrDefault(fallback)
    }

    fun getAppIcon(packageName: String, sizePx: Int = 128): ImageBitmap? {
        if (packageName == "__SCREEN_OFF__") return null
        iconCache.get(packageName)?.let { return it }
        return runCatching {
            val drawable = pm.getApplicationIcon(packageName)
            drawableToBitmap(drawable, sizePx).asImageBitmap().also {
                iconCache.put(packageName, it)
            }
        }.getOrNull()
    }

    fun isPackageInstalled(packageName: String): Boolean = runCatching {
        pm.getApplicationInfo(packageName, 0)
        true
    }.getOrDefault(false)

    private fun computeSortKey(label: String): String {
        val raw = runCatching { transliterator?.transliterate(label) }.getOrNull() ?: label
        return raw.trim().lowercase(Locale.ROOT)
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val bm = drawable.bitmap
            return if (bm.width > sizePx * 2 || bm.height > sizePx * 2) {
                Bitmap.createScaledBitmap(bm, sizePx, sizePx, true)
            } else bm
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
        val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(sizePx) ?: sizePx
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }
}
