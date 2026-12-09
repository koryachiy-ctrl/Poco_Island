package com.poco.c85island

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import kotlin.math.max
import kotlin.math.min

object BankHelper {

    data class BankAppItem(
        val label: String,
        val packageName: String,
        val icon: Drawable? = null
    )

    private val bankKeywords = listOf(
        "bank", "банк", "sber", "tinkoff", "tbank", "alfa",
        "vtb", "gazprom", "raiffeisen", "sovcom", "uralsib",
        "rosbank", "psbank", "otpbank", "pochtabank", "yoo"
    )

    fun findInstalledBankApps(context: Context): List<BankAppItem> {
        return findAllLaunchableApps(context, loadIcons = true).filter { item ->
            val pkg = item.packageName.lowercase()
            val lbl = item.label.lowercase()
            bankKeywords.any { kw -> pkg.contains(kw) || lbl.contains(kw) }
        }
    }

    fun findAllLaunchableApps(context: Context, loadIcons: Boolean = true): List<BankAppItem> {
        val result = mutableListOf<BankAppItem>()
        val seen = HashSet<String>()
        try {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
            for (ri in resolveInfos) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || !seen.add(pkg)) continue
                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                val icon = if (loadIcons) try { ri.loadIcon(pm) } catch (_: Exception) { null } else null
                result.add(BankAppItem(label = label, packageName = pkg, icon = icon))
            }

            val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (app in installedApps) {
                val pkg = app.packageName ?: continue
                if (pkg == context.packageName || seen.contains(pkg)) continue
                if (pm.getLaunchIntentForPackage(pkg) == null) continue
                seen.add(pkg)
                val label = try {
                    pm.getApplicationLabel(app).toString().trim().ifBlank { pkg }
                } catch (_: Exception) {
                    pkg
                }
                val icon = if (loadIcons) try { pm.getApplicationIcon(app) } catch (_: Exception) { null } else null
                result.add(BankAppItem(label = label, packageName = pkg, icon = icon))
            }
        } catch (e: Exception) {
            AppLogger.error(context, "Bank", "Failed listing launchable apps", e)
        }
        return result.sortedBy { it.label.lowercase() }
    }

    fun getAppLabelAndIcon(context: Context, packageName: String): Pair<String, Drawable?> {
        return try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            val label = pm.getApplicationLabel(appInfo).toString().trim().ifBlank { packageName }
            val icon = try { pm.getApplicationIcon(appInfo) } catch (_: Exception) { null }
            label to icon
        } catch (_: Exception) {
            packageName to null
        }
    }

    fun getSelectedBankLabel(context: Context): String {
        val pkg = Prefs.getBankPackage(context)
        if (pkg.isBlank()) return ""
        return getAppLabelAndIcon(context, pkg).first
    }

    fun extractVibrantColorFromIcon(drawable: Drawable?): Int {
        if (drawable == null) return Color.parseColor("#1A2233")
        return try {
            val size = 24
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)

            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var count = 0L

            var fallbackR = 0L
            var fallbackG = 0L
            var fallbackB = 0L
            var fallbackCount = 0L

            for (y in 0 until size) {
                for (x in 0 until size) {
                    val px = bmp.getPixel(x, y)
                    val a = Color.alpha(px)
                    if (a < 90) continue
                    val r = Color.red(px)
                    val g = Color.green(px)
                    val b = Color.blue(px)
                    fallbackR += r
                    fallbackG += g
                    fallbackB += b
                    fallbackCount++

                    val maxC = max(r, max(g, b))
                    val minC = min(r, min(g, b))
                    val sat = maxC - minC
                    val lum = (r + g + b) / 3
                    if (sat >= 28 && lum in 30..238) {
                        sumR += r
                        sumG += g
                        sumB += b
                        count++
                    }
                }
            }
            bmp.recycle()

            when {
                count > 0 -> Color.rgb((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
                fallbackCount > 0 -> Color.rgb((fallbackR / fallbackCount).toInt(), (fallbackG / fallbackCount).toInt(), (fallbackB / fallbackCount).toInt())
                else -> Color.parseColor("#1A2233")
            }
        } catch (_: Exception) {
            Color.parseColor("#1A2233")
        }
    }

    fun toDarkTileTint(baseColor: Int): Int {
        val r = (Color.red(baseColor) * 0.24f + 6f * 0.76f).toInt().coerceIn(8, 62)
        val g = (Color.green(baseColor) * 0.24f + 7f * 0.76f).toInt().coerceIn(8, 62)
        val b = (Color.blue(baseColor) * 0.24f + 10f * 0.76f).toInt().coerceIn(10, 68)
        return Color.rgb(r, g, b)
    }

    fun toTileBorderColor(baseColor: Int): Int {
        val r = (Color.red(baseColor) * 0.65f + 255f * 0.35f).toInt().coerceIn(60, 255)
        val g = (Color.green(baseColor) * 0.65f + 255f * 0.35f).toInt().coerceIn(60, 255)
        val b = (Color.blue(baseColor) * 0.65f + 255f * 0.35f).toInt().coerceIn(60, 255)
        return Color.argb(95, r, g, b)
    }

    fun openBankApp(context: Context, packageName: String): Boolean {
        return try {
            val launch = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                AppLogger.log(context, "Bank", "Opened app: $packageName")
                true
            } else {
                AppLogger.error(context, "Bank", "No launch intent for $packageName")
                false
            }
        } catch (e: Exception) {
            AppLogger.error(context, "Bank", "Failed opening $packageName", e)
            false
        }
    }
}
