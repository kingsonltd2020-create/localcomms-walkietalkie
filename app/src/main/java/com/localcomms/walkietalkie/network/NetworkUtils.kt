package com.localcomms.walkietalkie.network

import android.content.Context
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

object NetworkUtils {

    /**
     * Detects the device's active local Wi-Fi or Mobile Hotspot IPv4 address
     * without requiring internet access.
     */
    fun getLocalIpAddress(context: Context): String {
        // 1. Inspect network interfaces, prioritizing Wi-Fi / Hotspot interface names
        val preferredPrefixes = listOf("ap", "swlan", "wlan", "softap", "eth")
        val candidates = mutableListOf<Pair<Int, String>>()

        runCatching {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            for (networkInterface in interfaces) {
                if (!networkInterface.isUp || networkInterface.isLoopback) continue
                val ifaceName = networkInterface.name.lowercase()
                val addresses = Collections.list(networkInterface.inetAddresses)

                for (address in addresses) {
                    if (address is Inet4Address && !address.isLoopbackAddress) {
                        val hostAddress = address.hostAddress ?: continue
                        if (isPrivateIpv4(hostAddress)) {
                            val priority = preferredPrefixes.indexOfFirst { ifaceName.startsWith(it) }
                                .let { if (it >= 0) it else 99 }
                            candidates.add(priority to hostAddress)
                        }
                    }
                }
            }
        }

        if (candidates.isNotEmpty()) {
            return candidates.sortedBy { it.first }.first().second
        }

        // 2. Fallback to WifiManager legacy IP lookup
        runCatching {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val ipInt = wifiManager?.connectionInfo?.ipAddress ?: 0
            if (ipInt != 0) {
                val formatted = String.format(
                    "%d.%d.%d.%d",
                    ipInt and 0xff,
                    ipInt shr 8 and 0xff,
                    ipInt shr 16 and 0xff,
                    ipInt shr 24 and 0xff
                )
                if (formatted != "0.0.0.0") return formatted
            }
        }

        return "192.168.43.1"
    }

    private fun isPrivateIpv4(ip: String): Boolean {
        return ip.startsWith("192.168.") ||
            ip.startsWith("10.") ||
            ip.matches(Regex("^172\\.(1[6-9]|2[0-9]|3[0-1])\\..*"))
    }
}
