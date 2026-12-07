package com.gxbriel.soundo.backend

import com.gxbriel.soundo.backend.hitmo.HitmoProvider

object HitmoSearchProvider {
    suspend fun search(query: String, limit: Int = 5): List<TrackSearchResult> {
        return HitmoProvider.search(query, limit)
    }
}
