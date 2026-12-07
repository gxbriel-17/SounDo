package com.gxbriel.soundo.backend

import android.content.Context
import java.util.concurrent.atomic.AtomicReference

object SoundCloudHostCatalog {
    private const val ASSET_NAME = "soundcloud_hosts.txt"
    private val cache = AtomicReference<Set<String>?>(null)

    fun load(context: Context): Set<String> {
        cache.get()?.let { return it }
        val hosts = runCatching {
            context.assets.open(ASSET_NAME).bufferedReader().useLines { lines ->
                lines.map { it.trim() }
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .toSet()
            }
        }.getOrDefault(emptySet())
        cache.compareAndSet(null, hosts)
        return cache.get() ?: hosts
    }
}

