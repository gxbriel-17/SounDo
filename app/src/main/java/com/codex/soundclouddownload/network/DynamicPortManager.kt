package com.gxbriel.soundo.network

import java.net.ServerSocket

object DynamicPortManager {
    fun findAvailablePort(startPort: Int = 10080, endPort: Int = 10180): Int {
        for (port in startPort..endPort) {
            try {
                ServerSocket(port).use { socket ->
                    socket.reuseAddress = true
                    return socket.localPort
                }
            } catch (_: Exception) {
                // Port is occupied, check next
            }
        }
        // Fallback: system allocated free ephemeral port
        return ServerSocket(0).use { socket ->
            socket.localPort
        }
    }
}

