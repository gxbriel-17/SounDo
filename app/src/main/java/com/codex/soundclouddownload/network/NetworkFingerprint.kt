package com.gxbriel.soundo.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.security.MessageDigest

/**
 * Privacy-preserving network environment fingerprint.
 *
 * Computes a deterministic network profile ID from non-sensitive LinkProperties:
 *  - transport (WIFI, CELLULAR, ETHERNET, VPN, OTHER)
 *  - VPN state (treated as a distinct isolated network environment)
 *  - DNS server configuration (normalized IP addresses)
 *  - Default gateway / route characteristics
 *  - Subnet prefix (/24 for IPv4, /64 for IPv6)
 *  - Interface characteristics (name e.g. wlan0, rmnet0)
 *
 * NO sensitive identifiers are accessed or stored:
 *  - No IMEI / IMSI / MAC addresses
 *  - No BSSID or SSID plaintext
 *  - No precise or coarse geolocation
 *  - No user accounts or personal identifiers
 */
data class NetworkFingerprint(
    val transport: String,
    val isVpn: Boolean,
    val dnsList: List<String>,
    val gateway: String,
    val ipPrefix: String,
    val interfaceName: String,
    val profileId: String,
) {
    companion object {
        private const val TAG = "NetworkFingerprint"
        private const val CACHE_TTL_MS = 3_000L

        @Volatile
        private var cachedFingerprint: NetworkFingerprint? = null

        @Volatile
        private var cachedAtMs: Long = 0L

        fun cachedOrCompute(context: Context): NetworkFingerprint {
            val now = android.os.SystemClock.elapsedRealtime()
            val existing = cachedFingerprint
            if (existing != null && now - cachedAtMs < CACHE_TTL_MS) {
                return existing
            }
            return fromContext(context)
        }

        fun invalidateCache() {
            cachedFingerprint = null
            cachedAtMs = 0L
        }

        fun fromContext(context: Context): NetworkFingerprint {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNet = cm?.activeNetwork
            val caps = cm?.getNetworkCapabilities(activeNet)
            val linkProps = cm?.getLinkProperties(activeNet)

            val isVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

            val transport = when {
                caps == null -> "no_network"
                isVpn -> "vpn"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "other"
            }

            val dnsList = linkProps?.dnsServers
                ?.mapNotNull { it.hostAddress }
                ?.filter { it.isNotBlank() }
                ?.sorted()
                ?: emptyList()

            var gateway = "0.0.0.0"
            val routes = linkProps?.routes ?: emptyList()
            for (r in routes) {
                if (r.isDefaultRoute && r.gateway != null) {
                    gateway = r.gateway?.hostAddress ?: "0.0.0.0"
                    break
                }
            }

            var ipPrefix = "0.0.0"
            val addresses = linkProps?.linkAddresses ?: emptyList()
            for (la in addresses) {
                val ip = la.address.hostAddress ?: ""
                if (ip.contains(".")) {
                    val parts = ip.split(".")
                    if (parts.size >= 3) {
                        ipPrefix = "${parts[0]}.${parts[1]}.${parts[2]}"
                        break
                    }
                } else if (ip.contains(":")) {
                    val parts = ip.split(":")
                    if (parts.size >= 4) {
                        ipPrefix = "${parts[0]}:${parts[1]}:${parts[2]}:${parts[3]}"
                        break
                    }
                }
            }

            val iface = linkProps?.interfaceName ?: "unknown"

            val normalized = buildString {
                append("transport=").append(transport).append('|')
                append("vpn=").append(isVpn).append('|')
                append("dns=").append(dnsList.joinToString(",")).append('|')
                append("gateway=").append(gateway).append('|')
                append("prefix=").append(ipPrefix).append('|')
                append("iface=").append(iface)
            }

            val profileId = computeSha256Short(normalized)

            return NetworkFingerprint(
                transport = transport,
                isVpn = isVpn,
                dnsList = dnsList,
                gateway = gateway,
                ipPrefix = ipPrefix,
                interfaceName = iface,
                profileId = profileId,
            ).also {
                cachedFingerprint = it
                cachedAtMs = android.os.SystemClock.elapsedRealtime()
            }
        }

        fun fallbackForTransport(transport: String): NetworkFingerprint {
            val normalized = "fallback_transport=$transport"
            val profileId = "FB_" + computeSha256Short(normalized).take(8)
            return NetworkFingerprint(
                transport = transport,
                isVpn = transport.equals("vpn", ignoreCase = true),
                dnsList = emptyList(),
                gateway = "0.0.0.0",
                ipPrefix = "0.0.0",
                interfaceName = "fallback",
                profileId = profileId,
            )
        }

        private fun computeSha256Short(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(input.toByteArray(Charsets.UTF_8))
            return hash.joinToString("") { "%02x".format(it) }.take(12).uppercase()
        }
    }
}
