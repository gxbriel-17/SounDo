package com.gxbriel.soundo.backend

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class OrderedSegmentDownloaderTest {
    @Test fun readsAheadWhileAnEarlierSegmentIsSlow() {
        val laterStarted = CountDownLatch(1)
        val written = mutableListOf<Int>()
        OrderedSegmentDownloader.download(4, 2, fetch = { index ->
            if (index == 0) check(laterStarted.await(5, TimeUnit.SECONDS))
            if (index == 3) laterStarted.countDown()
            byteArrayOf(index.toByte())
        }, consume = { index, _ -> written.add(index) })
        assertEquals(listOf(0, 1, 2, 3), written)
    }

    @Test fun fetchesConcurrentlyAndWritesInManifestOrder() {
        val secondStarted = CountDownLatch(1)
        val written = mutableListOf<Int>()
        OrderedSegmentDownloader.download(5, 3, fetch = { index ->
            if (index == 0) check(secondStarted.await(5, TimeUnit.SECONDS))
            if (index == 1) secondStarted.countDown()
            byteArrayOf(index.toByte())
        }, consume = { index, bytes ->
            assertEquals(index, bytes.single().toInt())
            written.add(index)
        })
        assertEquals(listOf(0, 1, 2, 3, 4), written)
    }

    @Test fun propagatesFetchFailure() {
        val failure = IOException("network")
        try {
            OrderedSegmentDownloader.download(2, fetch = { throw failure }, consume = { _, _ -> })
            fail("Expected failure")
        } catch (actual: IOException) {
            assertSame(failure, actual)
        }
    }
}
