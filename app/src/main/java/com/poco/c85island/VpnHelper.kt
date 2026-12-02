package com.poco.c85island

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings

object VpnHelper {

    data class VpnAppItem(
        val label: String,
        val packageName: String
    )

    fun isVpnActive(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val networks = cm.allNetworks
            networks.any { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
        } catch (e: Exception) {
            AppLogger.error(context, "VPN", "Failed checking VPN state", e)
            false
        }
    }

    fun findInstalledVpnApps(context: Context): List<VpnAppItem> {
        val result = mutableListOf<VpnAppItem>()
        try {
            val pm = context.packageManager
            val vpnIntent = Intent("android.net.VpnService")
            val services = pm.queryIntentServices(vpnIntent, PackageManager.MATCH_ALL)
            val seen = HashSet<String>()
            for (ri in services) {
                val pkg = ri.serviceInfo?.packageName ?: continue
                if (pkg == context.packageName || !seen.add(pkg)) continue
                val appInfo = pm.getApplicationInfo(pkg, 0)
                val label = pm.getApplicationLabel(appInfo).toString()
                result.add(VpnAppItem(label, pkg))
            }
        } catch (e: Exception) {
            AppLogger.error(context, "VPN", "Failed listing VPN apps", e)
        }
        return result.sortedBy { it.label }
    }

    fun openConfiguredVpn(context: Context) {
        val pkg = Prefs.getVpnPackage(context)
        try {
            if (pkg.isNotBlank()) {
                val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                    AppLogger.log(context, "VPN", "Opened VPN app: $pkg")
                    return
                }
            }
            val sysIntent = Intent(Settings.ACTION_VPN_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(sysIntent)
            AppLogger.log(context, "VPN", "Opened system VPN settings")
        } catch (e: Exception) {
            AppLogger.error(context, "VPN", "Failed opening VPN", e)
        }
    }
}
