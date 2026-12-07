package com.gxbriel.soundo.network

data class LocalProxyEndpoint(
    val host: String = "127.0.0.1",
    val port: Int = 1080
) {
    fun toSocks5Url(): String = "socks5h://$host:$port"
    fun toHttpUrl(): String = "http://$host:$port"
}

