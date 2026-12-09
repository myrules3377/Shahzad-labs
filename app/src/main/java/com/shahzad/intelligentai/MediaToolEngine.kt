package com.shahzad.intelligentai

import android.media.MediaMetadataRetriever
import android.net.Uri
import java.net.URI
import java.util.Locale

data class VideoSourceReport(
    val normalizedUrl: String,
    val scheme: String,
    val extension: String,
    val likelyStreamable: Boolean,
    val note: String
)

object MediaToolEngine {
    fun analyzeVideoSource(raw: String): VideoSourceReport {
        val value = raw.trim()
        require(value.isNotBlank()) { "Video link ya source enter karein." }
        val uri = runCatching { URI(value) }.getOrElse {
            throw IllegalArgumentException("Valid http/https video URL enter karein.")
        }
        require(uri.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") && !uri.host.isNullOrBlank()) {
            "Sirf valid HTTP/HTTPS URL supported hai."
        }
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val extension = path.substringAfterLast('.', "").takeIf { it.length in 2..5 } ?: "unknown"
        val direct = extension in setOf("mp4", "m4v", "webm", "mp3", "m4a", "aac", "wav", "ogg")
        val playlist = extension in setOf("m3u8", "mpd")
        val note = when {
            direct -> "Direct media extension detected. Server headers, codec and access permissions still need playback verification."
            playlist -> "Streaming playlist detected. Playback depends on stream format, DRM and server support."
            else -> "This may be a webpage or unsupported source. A direct media URL may be required."
        }
        return VideoSourceReport(value, uri.scheme.orEmpty(), extension, direct || playlist, note)
    }

    fun buildSrt(lines: List<String>, startSeconds: Int = 0, secondsPerLine: Int = 3): String {
        val subtitles = lines.map(String::trim).filter(String::isNotEmpty)
        require(subtitles.isNotEmpty()) { "Kam az kam ek non-empty subtitle line enter karein." }
        require(startSeconds >= 0) { "Start time zero ya positive hona chahiye." }
        require(secondsPerLine in 1..30) { "Duration 1 se 30 seconds ke darmiyan honi chahiye." }
        require(startSeconds.toLong() + subtitles.size.toLong() * secondsPerLine <= Int.MAX_VALUE) {
            "Subtitle duration supported range se zyada hai."
        }
        return subtitles.mapIndexed { index, line ->
            val start = startSeconds + index * secondsPerLine
            val end = start + secondsPerLine
            "${index + 1}\n${timestamp(start)} --> ${timestamp(end)}\n${line.trim()}"
        }.joinToString("\n\n")
    }

    fun bitrateSuggestion(target: String): String {
        val choice = target.lowercase(Locale.ROOT)
        return when {
            "speech" in choice || "voice" in choice || "podcast" in choice ->
                "Speech/podcast: MP3 or AAC, mono 64–96 kbps; use 128 kbps if clarity is more important than size."
            "music" in choice || "high" in choice ->
                "Music/high quality: AAC 192–256 kbps or MP3 192–320 kbps; source quality limits the result."
            "small" in choice || "size" in choice || "low" in choice ->
                "Smaller file: AAC 64–96 kbps for speech or 96–128 kbps for general audio. Lower bitrate can reduce quality."
            else -> "General use: AAC 128–192 kbps or MP3 128–192 kbps. Choose based on source quality and file-size needs."
        }
    }

    fun inspectRemoteMedia(rawUrl: String): String {
        val source = analyzeVideoSource(rawUrl)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(source.normalizedUrl, emptyMap())
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?: "Unavailable"
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?: "Unavailable"
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?: "Unavailable"
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?: "Unavailable"
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?: "Unavailable"
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?: "0"
            "Source: ${source.normalizedUrl}\\nMIME: $mime\\nDuration: $duration ms\\nResolution: $width × $height\\nBitrate: $bitrate bps\\nRotation: $rotation°\\nMetadata source: remote media stream"
        } catch (e: Exception) {
            throw IllegalStateException("Remote media metadata read nahi ho saka. Direct accessible media URL, supported codec aur server access required hain.")
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun inspectLocalMedia(uri: Uri, context: android.content.Context): String {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: "Unknown"
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "Unknown"
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "Unknown"
            val mime = context.contentResolver.getType(uri) ?: "Unknown"
            "MIME: $mime\nDuration: ${duration} ms\nResolution: ${width} × ${height}\nSource: local device URI"
        } catch (e: Exception) {
            throw IllegalStateException("Is media ka metadata read nahi ho saka: ${e.message ?: "unsupported format"}")
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun timestamp(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return "%02d:%02d:%02d,000".format(Locale.ROOT, h, m, s)
    }
}
