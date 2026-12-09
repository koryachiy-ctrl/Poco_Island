package com.poco.c85island

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

object BankHelper {

    data class BankAppItem(
        val label: String,
        val packageName: String,
        val icon: Drawable? = null
    )

    fun findInstalledBankApps(context: Context): List<BankAppItem> {
        return findAllLaunchableApps(context).filter { item ->
            item.packageName.contains("bank", ignoreCase = true) ||
                item.label.contains("bank", ignoreCase = true)
        }
    }

    fun findAllLaunchableApps(context: Context): List<BankAppItem> {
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
                val icon = try { ri.loadIcon(pm) } catch (_: Exception) { null }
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
                val icon = try { pm.getApplicationIcon(app) } catch (_: Exception) { null }
                result.add(BankAppItem(label = label, packageName = pkg, icon = icon))
            }
        } catch (e: Exception) {
            AppLogger.error(context, "Bank", "Failed listing launchable apps", e)
        }
        return result.sortedBy { it.label.lowercase() }
    }

    fun getSelectedBankLabel(context: Context): String {
        val pkg = Prefs.getBankPackage(context)
        if (pkg.isBlank()) return ""
        return try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    fun openBankApp(context: Context, packageName: String): Boolean {
        return try {
            val launch = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                AppLogger.log(context, "Bank", "Opened app as bank: $packageName")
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
