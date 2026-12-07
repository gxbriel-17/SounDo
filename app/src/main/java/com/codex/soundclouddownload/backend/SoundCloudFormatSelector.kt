package com.gxbriel.soundo.backend

object SoundCloudFormatSelector {

    fun selectBestAudioFormat(metadata: SoundCloudMetadata): AudioFormatOption? {
        if (metadata.formats.isEmpty()) return null

        // Prefer highest bitrate AAC / OPUS or MP3
        return metadata.formats
            .sortedByDescending { it.bitrate ?: 0L }
            .firstOrNull() ?: metadata.formats.first()
    }

    fun filterByCodec(metadata: SoundCloudMetadata, codec: String): List<AudioFormatOption> {
        return metadata.formats.filter { 
            it.acodec?.contains(codec, ignoreCase = true) == true ||
            it.ext.contains(codec, ignoreCase = true)
        }
    }
}

