@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gxbriel.soundo.playback

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import java.io.FileInputStream

/** Supplies a complete seek map for local files with consecutive sidx fragments. */
internal class LocalFragmentExtractorsFactory(
    private val context: Context,
    private val delegate: DefaultExtractorsFactory,
) : ExtractorsFactory {
    override fun createExtractors(): Array<Extractor> = delegate.createExtractors()

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> {
        val extractors = delegate.createExtractors(uri, responseHeaders)
        val index = runCatching {
            val stream = when (uri.scheme) {
                "file" -> FileInputStream(requireNotNull(uri.path))
                "content" -> context.contentResolver.openFileDescriptor(uri, "r")
                    ?.let { ParcelFileDescriptor.AutoCloseInputStream(it) }
                else -> null
            }
            stream?.use { LocalFragmentIndex.read(it.channel) }
        }.getOrNull() ?: return extractors
        return extractors.map { extractor ->
            if (extractor !is FragmentedMp4Extractor) extractor else object : Extractor by extractor {
                override fun init(output: ExtractorOutput) {
                    extractor.init(object : ExtractorOutput by output {
                        override fun seekMap(seekMap: SeekMap) {
                            output.seekMap(FragmentSeekMap(index))
                        }
                    })
                }
            }
        }.toTypedArray()
    }
}

private class FragmentSeekMap(private val index: LocalFragmentIndex) : SeekMap {
    override fun isSeekable() = true
    override fun getDurationUs() = index.durationUs

    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        val points = index.points
        val found = points.binarySearch { it.timeUs.compareTo(timeUs) }
        val before = if (found >= 0) found else (-found - 2).coerceAtLeast(0)
        fun point(i: Int) = SeekPoint(points[i].timeUs, points[i].position)
        return if (found < 0 && before < points.lastIndex) {
            SeekMap.SeekPoints(point(before), point(before + 1))
        } else SeekMap.SeekPoints(point(before))
    }
}
