package com.gxbriel.soundo.search

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gxbriel.soundo.backend.ProviderSearchSupport
import com.gxbriel.soundo.backend.ProviderStatus
import com.gxbriel.soundo.backend.SearchSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchV4DeviceTest {
    @Test fun liveSearchReportsEachProvider() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val state = GlobalSearchMerger.executeProgressiveSearchOutcomes(
            "M83 Midnight City", ProviderSearchSupport.buildWaveProviders(context, "M83 Midnight City"),
        )
        assertEquals(SearchSource.values().toSet(), state.providerOutcomes.keys)
        state.providerOutcomes.values.forEach {
            Log.i("SearchV4QA", "source=${it.source} status=${it.status} candidates=${it.candidateCount} unique=${it.uniqueCount} duplicates=${it.duplicateCount} ms=${it.latencyMs}")
        }
        assertTrue("All providers failed or returned no results", state.providerOutcomes.values.any { it.status == ProviderStatus.SUCCESS })
        assertTrue(state.results.size <= 15)
        assertTrue(state.results.all { it.canonicalUrl.isNotBlank() })
    }
}
