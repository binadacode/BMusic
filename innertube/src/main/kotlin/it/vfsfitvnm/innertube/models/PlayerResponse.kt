package it.vfsfitvnm.innertube.models

import kotlin.math.abs
import kotlinx.serialization.Serializable

enum class AudioQuality {
    Highest,
    Medium,
    Low
}

enum class AudioCodec {
    Auto,
    Opus,
    AAC
}

@Serializable
data class PlayerResponse(
    val playabilityStatus: PlayabilityStatus? = null,
    val playerConfig: PlayerConfig? = null,
    val streamingData: StreamingData? = null,
    val videoDetails: VideoDetails? = null,
) {
    /**
     * Returns loudness in dB relative to YouTube's -14 LUFS reference level.
     * Positive values mean the track is louder than -14 LUFS and should be attenuated.
     */
    fun effectiveLoudnessDb(format: StreamingData.AdaptiveFormat? = null): Float? =
        format?.loudnessDb?.toFloat()
            ?: playerConfig?.audioConfig?.relativeLoudnessDb

    @Serializable
    data class PlayabilityStatus(
        val status: String? = null,
        val reason: String? = null
    )

    @Serializable
    data class PlayerConfig(
        val audioConfig: AudioConfig? = null
    ) {
        @Serializable
        data class AudioConfig(
            private val loudnessDb: Double? = null,
            val perceptualLoudnessDb: Double? = null,
            val trackAbsoluteLoudnessLkfs: Double? = null,
            val loudnessTargetLkfs: Double? = null,
        ) {
            val relativeLoudnessDb: Float?
                get() {
                    val target = loudnessTargetLkfs ?: -14.0
                    return (perceptualLoudnessDb?.minus(target)
                        ?: trackAbsoluteLoudnessLkfs?.minus(target)
                        ?: loudnessDb)?.toFloat()
                }

            // Legacy helper kept for source compatibility
            val normalizedLoudnessDb: Float?
                get() = relativeLoudnessDb
        }
    }

    @Serializable
    data class StreamingData(
        val expiresInSeconds: String? = null,
        val adaptiveFormats: List<AdaptiveFormat>? = null
    ) {
        val highestQualityFormat: AdaptiveFormat?
            get() = bestAudioFormat(AudioQuality.Highest, AudioCodec.Auto)

        fun bestAudioFormat(
            quality: AudioQuality = AudioQuality.Highest,
            codec: AudioCodec = AudioCodec.Auto
        ): AdaptiveFormat? =
            rankedAudioFormats(quality, codec).firstOrNull()
                ?: adaptiveFormats?.filter { it.isAudio }?.maxByOrNull { it.perceptualQualityScore }

        fun rankedAudioFormats(
            quality: AudioQuality = AudioQuality.Highest,
            codec: AudioCodec = AudioCodec.Auto
        ): List<AdaptiveFormat> {
            val allAudio = adaptiveFormats
                ?.filter { it.isAudio && it.url != null }
                .orEmpty()
            if (allAudio.isEmpty()) return emptyList()

            // Prefer codecs reliably decoded by Android MediaCodec / ExoPlayer
            val supportedAudio = allAudio.filter { it.isSupportedMusicCodec }.ifEmpty { allAudio }

            // Prefer original / default audio track over auto-dubbed tracks
            val originalTrackAudio = supportedAudio.preferOriginalAudioTrack()

            // Prefer uncompressed dynamic range (non-DRC) tracks over DRC tracks
            val preferredDynamicRange = originalTrackAudio.filter { !it.isDrcAudio }
                .ifEmpty { originalTrackAudio }

            // Prefer native stereo (2ch) over multichannel downmix or mono for music playback
            val stereoPreferred = preferredDynamicRange.filter { it.isStereoOrUnknown }
                .ifEmpty { preferredDynamicRange }

            // Apply codec preference while preserving non-matching codecs as fallbacks
            val primaryPool = when (codec) {
                AudioCodec.Auto -> stereoPreferred
                AudioCodec.Opus -> stereoPreferred.filter { it.isOpus }.ifEmpty { stereoPreferred }
                AudioCodec.AAC -> stereoPreferred.filter { it.isAac }.ifEmpty { stereoPreferred }
            }

            val rankedPrimary = rankByQuality(primaryPool, quality)
            val primaryIds = rankedPrimary.toSet()
            val fallbacks = rankByQuality(
                supportedAudio.filterNot { it in primaryIds },
                quality
            )
            return rankedPrimary + fallbacks
        }

        private fun List<AdaptiveFormat>.preferOriginalAudioTrack(): List<AdaptiveFormat> {
            if (none { it.audioTrack != null }) return this
            val defaults = filter { it.audioTrack == null || it.audioTrack.audioIsDefault == true }
            if (defaults.isNotEmpty()) return defaults
            val originals = filter {
                it.audioTrack?.displayName?.contains("original", ignoreCase = true) == true
            }
            return originals.ifEmpty { this }
        }

        private fun rankByQuality(
            formats: List<AdaptiveFormat>,
            quality: AudioQuality
        ): List<AdaptiveFormat> = when (quality) {
            AudioQuality.Highest -> formats.sortedWith(
                compareByDescending<AdaptiveFormat> { it.perceptualQualityScore }
                    .thenByDescending { it.audioSampleRate ?: 0 }
                    .thenByDescending { it.effectiveBitrate }
            )

            AudioQuality.Medium -> {
                val targetBitrate = 96_000L
                val mediumBand = formats.filter { it.effectiveBitrate in 55_000L..110_000L }
                if (mediumBand.isNotEmpty()) {
                    mediumBand.sortedWith(
                        compareByDescending<AdaptiveFormat> { it.perceptualQualityScore }
                            .thenByDescending { it.audioSampleRate ?: 0 }
                    ) + formats.filterNot { it in mediumBand.toSet() }
                        .sortedBy { abs(it.effectiveBitrate - targetBitrate) }
                } else {
                    formats.sortedWith(
                        compareBy<AdaptiveFormat> { abs(it.effectiveBitrate - targetBitrate) }
                            .thenByDescending { it.perceptualQualityScore }
                    )
                }
            }

            AudioQuality.Low -> {
                val listenableLow = formats.filter { it.effectiveBitrate >= 40_000L }
                val ultraLow = formats.filter { it.effectiveBitrate < 40_000L }
                listenableLow.sortedWith(
                    compareBy<AdaptiveFormat> { it.effectiveBitrate }
                        .thenByDescending { it.isOpus }
                        .thenByDescending { it.audioSampleRate ?: 0 }
                ) + ultraLow.sortedByDescending { it.perceptualQualityScore }
            }
        }

        @Serializable
        data class AudioTrack(
            val displayName: String? = null,
            val id: String? = null,
            val audioIsDefault: Boolean? = null
        )

        @Serializable
        data class AdaptiveFormat(
            val itag: Int,
            val mimeType: String,
            val bitrate: Long? = null,
            val averageBitrate: Long? = null,
            val contentLength: Long? = null,
            val audioQuality: String? = null,
            val approxDurationMs: Long? = null,
            val lastModified: Long? = null,
            val loudnessDb: Double? = null,
            val audioSampleRate: Int? = null,
            val audioChannels: Int? = null,
            val isDrc: Boolean? = null,
            val xtags: String? = null,
            val audioTrack: AudioTrack? = null,
            val url: String? = null,
            val signatureCipher: String? = null,
        ) {
            val isAudio: Boolean
                get() = mimeType.startsWith("audio/", ignoreCase = true)

            val isOpus: Boolean
                get() = mimeType.contains("opus", ignoreCase = true)

            val isAac: Boolean
                get() = mimeType.contains("mp4a", ignoreCase = true) ||
                    mimeType.contains("aac", ignoreCase = true)

            val isHeAac: Boolean
                get() = mimeType.contains("mp4a.40.5", ignoreCase = true)

            val isFlac: Boolean
                get() = mimeType.contains("flac", ignoreCase = true)

            val isSupportedMusicCodec: Boolean
                get() = isOpus || isAac || isFlac ||
                    mimeType.contains("vorbis", ignoreCase = true)

            val isDrcAudio: Boolean
                get() = isDrc == true ||
                    xtags?.contains("drc", ignoreCase = true) == true ||
                    url?.contains("drc%3D1", ignoreCase = true) == true ||
                    url?.contains("drc=1", ignoreCase = true) == true

            val isStereoOrUnknown: Boolean
                get() = audioChannels == null || audioChannels == 2

            val effectiveBitrate: Long
                get() = averageBitrate ?: bitrate ?: 0L

            /**
             * Perceptual quality score weighting codec efficiency and Android's native 48 kHz mixer:
             * Opus 48 kHz (e.g. itag 251) avoids 44.1->48 kHz resampling and delivers higher
             * perceptual fidelity per bit than AAC-LC (itag 140), while higher-bitrate AAC (itag 141)
             * still outranks lower-bitrate Opus.
             */
            val perceptualQualityScore: Double
                get() {
                    val codecMultiplier = when {
                        isFlac -> 2.0
                        isOpus -> 1.25
                        isHeAac -> 0.85
                        isAac -> 1.0
                        else -> 0.9
                    }
                    val sampleRateBonus = if ((audioSampleRate ?: 0) >= 48_000) 2_000.0 else 0.0
                    return effectiveBitrate * codecMultiplier + sampleRateBonus
                }
        }
    }

    @Serializable
    data class VideoDetails(
        val videoId: String? = null,
        val title: String? = null,
        val author: String? = null,
        val lengthSeconds: String? = null
    )
}
