package com.myiptv.tv.core.net

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    /**
     * Adresse IPv4 privée de l'appareil sur le réseau local (Wi-Fi ou Ethernet).
     * Les interfaces wlan / eth sont privilégiées ; les interfaces VPN / mobiles sont ignorées.
     */
    fun localIpv4(): String? {
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
        val candidates = interfaces
            .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) }
            .filterNot { it.name.startsWith("tun") || it.name.startsWith("ppp") || it.name.startsWith("rmnet") }
            .sortedBy {
                when {
                    it.name.startsWith("wlan") -> 0
                    it.name.startsWith("eth") -> 1
                    else -> 2
                }
            }
        for (networkInterface in candidates) {
            val address = networkInterface.inetAddresses.toList()
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
            if (address != null) return address.hostAddress
        }
        return null
    }
}
