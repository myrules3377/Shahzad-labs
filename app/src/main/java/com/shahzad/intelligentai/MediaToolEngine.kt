package com.shahzad.intelligentai

import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaCodec
import android.media.MediaMuxer
import android.media.MediaFormat
import android.net.Uri
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import android.graphics.Bitmap
import java.nio.ByteBuffer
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

    fun parseTimestampMs(raw: String): Long {
        val value = raw.trim().lowercase(Locale.ROOT)
        if (value.isBlank()) return 0L
        val numeric = value.removeSuffix("seconds").removeSuffix("second").removeSuffix("secs").removeSuffix("sec").removeSuffix("s").trim()
        val milliseconds = if (numeric.matches(Regex("\\d+(?:\\.\\d+)?"))) {
            (numeric.toDouble() * 1_000.0).toLong()
        } else {
            val parts = numeric.split(":")
            require(parts.size in 2..3) { "Timestamp seconds, MM:SS ya HH:MM:SS format mein dein." }
            val seconds = parts.last().toDoubleOrNull()
                ?: throw IllegalArgumentException("Timestamp ka seconds hissa valid nahi.")
            require(seconds >= 0 && seconds < 60) { "Timestamp seconds 0 se 59.999 ke darmiyan hone chahiye." }
            val minutes = parts[parts.lastIndex - 1].toLongOrNull()
                ?: throw IllegalArgumentException("Timestamp minutes valid nahi.")
            require(minutes >= 0 && (parts.size == 2 || minutes < 60)) { "Timestamp minutes valid range mein nahi." }
            val hours = if (parts.size == 3) parts[0].toLongOrNull()
                ?: throw IllegalArgumentException("Timestamp hours valid nahi.") else 0L
            require(hours >= 0) { "Timestamp hours negative nahi ho sakte." }
            ((hours * 3600 + minutes * 60) * 1_000L) + (seconds * 1_000.0).toLong()
        }
        require(milliseconds in 0L..(7L * 24 * 60 * 60 * 1_000)) {
            "Thumbnail timestamp zero se 7 din ke darmiyan hona chahiye."
        }
        return milliseconds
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


    fun extractAudio(context: android.content.Context, sourceUri: Uri): Uri =
        extractAudioWithSource(context) { it.setDataSource(context, sourceUri, null) }

    fun extractAudioFromBytes(context: android.content.Context, bytes: ByteArray): Uri {
        require(bytes.isNotEmpty() && bytes.size <= 15 * 1024 * 1024) { "Audio/video attachment 15 MB ya us se chhoti honi chahiye." }
        val temp = java.io.File.createTempFile("shahzad_media_", ".input", context.cacheDir)
        return try {
            temp.writeBytes(bytes)
            extractAudioWithSource(context) { it.setDataSource(temp.absolutePath) }
        } finally {
            temp.delete()
        }
    }

    private fun extractAudioWithSource(
        context: android.content.Context,
        configureSource: (MediaExtractor) -> Unit
    ): Uri {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var outputUri: Uri? = null
        var muxerStarted = false
        try {
            configureSource(extractor)
            val audioTrack = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalArgumentException("Selected video mein audio track nahi mila.")
            val sourceFormat = extractor.getTrackFormat(audioTrack)
            val audioMime = sourceFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            require(audioMime == "audio/mp4a-latm") {
                "Is audio codec ko M4A output mein safely remux nahi kiya ja sakta. AAC audio track required hai."
            }
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "ShahzadPremium_audio_\${System.currentTimeMillis()}.m4a")
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/ShahzadPremium")
            }
            outputUri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Audio output file create nahi ho saka.")
            val descriptor = context.contentResolver.openFileDescriptor(outputUri, "w")
                ?: throw IllegalStateException("Audio output stream open nahi ho saka.")
            descriptor.use { pfd ->
                muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outputTrack = muxer!!.addTrack(sourceFormat)
                muxer!!.start()
                muxerStarted = true
                extractor.selectTrack(audioTrack)
                val maxInput = if (sourceFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                    sourceFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(64 * 1024, 4 * 1024 * 1024)
                else 1024 * 1024
                val buffer = ByteBuffer.allocate(maxInput)
                val info = MediaCodec.BufferInfo()
                var samples = 0
                while (true) {
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = extractor.sampleTime
                    info.flags = extractor.sampleFlags
                    muxer!!.writeSampleData(outputTrack, buffer, info)
                    samples++
                    if (!extractor.advance()) break
                }
                require(samples > 0) { "Selected video mein readable AAC audio samples nahi mile." }
                muxer!!.stop()
                muxerStarted = false
            }
            return outputUri
        } catch (e: Exception) {
            outputUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            throw IllegalStateException(e.message ?: "Audio extraction fail ho gayi.")
        } finally {
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    fun extractThumbnail(context: android.content.Context, sourceUri: Uri, timeMs: Long = 0L): Uri =
        extractThumbnailWithSource(context, timeMs) { it.setDataSource(context, sourceUri) }

    fun extractThumbnailFromBytes(context: android.content.Context, bytes: ByteArray, timeMs: Long = 0L): Uri {
        require(bytes.isNotEmpty() && bytes.size <= 15 * 1024 * 1024) { "Video attachment 15 MB ya us se chhoti honi chahiye." }
        val temp = java.io.File.createTempFile("shahzad_video_", ".input", context.cacheDir)
        return try {
            temp.writeBytes(bytes)
            extractThumbnailWithSource(context, timeMs) { it.setDataSource(temp.absolutePath) }
        } finally {
            temp.delete()
        }
    }

    private fun extractThumbnailWithSource(
        context: android.content.Context,
        timeMs: Long,
        configureSource: (MediaMetadataRetriever) -> Unit
    ): Uri {
        require(timeMs >= 0L) { "Thumbnail time zero ya positive hona chahiye." }
        val retriever = MediaMetadataRetriever()
        var outputUri: Uri? = null
        var frame: Bitmap? = null
        try {
            configureSource(retriever)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            require(duration == null || timeMs <= duration) { "Thumbnail time video duration se zyada hai." }
            frame = retriever.getFrameAtTime(timeMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: throw IllegalStateException("Is video se thumbnail frame nahi mil saka.")
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "ShahzadPremium_thumbnail_\${System.currentTimeMillis()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ShahzadPremium")
            }
            outputUri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Thumbnail output file create nahi ho saka.")
            context.contentResolver.openOutputStream(outputUri)?.use { stream ->
                if (!frame!!.compress(Bitmap.CompressFormat.JPEG, 92, stream)) {
                    throw IllegalStateException("Thumbnail JPEG save nahi ho saka.")
                }
            } ?: throw IllegalStateException("Thumbnail output stream open nahi ho saka.")
            return outputUri
        } catch (e: Exception) {
            outputUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            throw IllegalStateException(e.message ?: "Thumbnail extraction fail ho gayi.")
        } finally {
            frame?.recycle()
            runCatching { retriever.release() }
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
