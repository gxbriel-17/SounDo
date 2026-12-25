package com.gxbriel.soundo.backend

import com.gxbriel.soundo.backend.hitmo.HitmoProvider

object HitmoSearchProvider {
    suspend fun search(query: String, limit: Int = 5): List<TrackSearchResult> =
        HitmoProvider.search(query, limit)

    suspend fun searchOutcome(query: String, limit: Int = 5, offset: Int = 0): ProviderSearchOutcome =
        HitmoProvider.searchOutcome(query, limit, offset)
}
