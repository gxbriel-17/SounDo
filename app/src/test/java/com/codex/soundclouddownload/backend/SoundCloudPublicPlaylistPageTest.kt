package com.gxbriel.soundo.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SoundCloudPublicPlaylistPageTest {
    private val url = "https://soundcloud.com/owner/sets/example"
    private val page = """
        <script>window.__sc_hydration = [
          {"hydratable":"playlist","data":{"permalink_url":"https://soundcloud.com/other/sets/example","title":"Other"}},
          {"hydratable":"playlist","data":{"permalink_url":"$url","title":"Example","tracks":[{"id":2},{"id":1}]}}
        ];</script>
    """.trimIndent()

    @Test
    fun `selects only requested playlist and preserves track order`() {
        val playlist = parsePublicPlaylistPage(page, "$url?utm_source=test")
        assertEquals("Example", playlist.getString("title"))
        assertEquals(2, playlist.getJSONArray("tracks").getJSONObject(0).getInt("id"))
        assertEquals(1, playlist.getJSONArray("tracks").getJSONObject(1).getInt("id"))
    }

    @Test
    fun `rejects unrelated or missing metadata`() {
        assertThrows(IllegalStateException::class.java) {
            parsePublicPlaylistPage(page, "https://soundcloud.com/owner/sets/missing")
        }
        assertThrows(IllegalStateException::class.java) { parsePublicPlaylistPage("<html></html>", url) }
    }
}
