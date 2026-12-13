import it.vfsfitvnm.innertube.models.AudioCodec
import it.vfsfitvnm.innertube.models.AudioQuality
import it.vfsfitvnm.innertube.models.PlayerResponse
import it.vfsfitvnm.innertube.models.PlayerResponse.PlayerConfig
import it.vfsfitvnm.innertube.models.PlayerResponse.StreamingData
import it.vfsfitvnm.innertube.models.PlayerResponse.StreamingData.AdaptiveFormat
import it.vfsfitvnm.innertube.models.PlayerResponse.StreamingData.AudioTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AudioFormatSelectionTest {

    private fun format(
        itag: Int,
        mimeType: String,
        bitrate: Long,
        averageBitrate: Long = bitrate,
        sampleRate: Int = 48_000,
        channels: Int = 2,
        isDrc: Boolean? = null,
        xtags: String? = null,
        audioTrack: AudioTrack? = null,
        loudnessDb: Double? = null,
        url: String? = "https://example.com/stream/$itag"
    ) = AdaptiveFormat(
        itag = itag,
        mimeType = mimeType,
        bitrate = bitrate,
        averageBitrate = averageBitrate,
        audioSampleRate = sampleRate,
        audioChannels = channels,
        isDrc = isDrc,
        xtags = xtags,
        audioTrack = audioTrack,
        loudnessDb = loudnessDb,
        url = url
    )

    @Test
    fun prefersOpus251OverAac140RegardlessOfOrder() {
        val opus251 = format(251, "audio/webm; codecs=\"opus\"", 148_000, 131_000, sampleRate = 48_000)
        val aac140 = format(140, "audio/mp4; codecs=\"mp4a.40.2\"", 131_000, 129_500, sampleRate = 44_100)

        // Even when AAC 140 comes AFTER Opus 251 (which broke legacy findLast)
        val streamingData = StreamingData(adaptiveFormats = listOf(opus251, aac140))
        val selected = streamingData.bestAudioFormat(AudioQuality.Highest, AudioCodec.Auto)
        assertEquals(251, selected?.itag)
    }

    @Test
    fun prefersHigherBitrateFormatsOverStandard251And140() {
        val opus251 = format(251, "audio/webm; codecs=\"opus\"", 155_000, 135_000, sampleRate = 48_000)
        val aac141 = format(141, "audio/mp4; codecs=\"mp4a.40.2\"", 256_000, 256_000, sampleRate = 44_100)
        val opus774 = format(774, "audio/webm; codecs=\"opus\"", 260_000, 256_000, sampleRate = 48_000)

        // 256k AAC beats 135k Opus
        assertEquals(
            141,
            StreamingData(adaptiveFormats = listOf(opus251, aac141))
                .bestAudioFormat(AudioQuality.Highest, AudioCodec.Auto)?.itag
        )

        // 256k Opus beats 256k AAC
        assertEquals(
            774,
            StreamingData(adaptiveFormats = listOf(opus251, aac141, opus774))
                .bestAudioFormat(AudioQuality.Highest, AudioCodec.Auto)?.itag
        )
    }

    @Test
    fun avoidsDrcCompressedTracksWhenUncompressedExists() {
        val clean251 = format(251, "audio/webm; codecs=\"opus\"", 145_000, 132_000, isDrc = false)
        val drc251 = format(251, "audio/webm; codecs=\"opus\"", 160_000, 150_000, isDrc = true, url = "https://example.com/drc")
        val drcXtag251 = format(251, "audio/webm; codecs=\"opus\"", 162_000, 152_000, xtags = "drc=1", url = "https://example.com/xtag-drc")

        val selected = StreamingData(adaptiveFormats = listOf(clean251, drc251, drcXtag251))
            .bestAudioFormat(AudioQuality.Highest, AudioCodec.Auto)
        assertEquals("https://example.com/stream/251", selected?.url)
    }

    @Test
    fun prefersDefaultOriginalAudioTrackOverDubbedTracks() {
        val original = format(
            251,
            "audio/webm; codecs=\"opus\"",
            144_000,
            130_000,
            audioTrack = AudioTrack("English (US) original", "en-US.4", audioIsDefault = true),
            url = "https://example.com/original"
        )
        val dubbed = format(
            251,
            "audio/webm; codecs=\"opus\"",
            156_000,
            142_000,
            audioTrack = AudioTrack("Spanish", "es.3", audioIsDefault = false),
            url = "https://example.com/dubbed"
        )

        val selected = StreamingData(adaptiveFormats = listOf(original, dubbed))
            .bestAudioFormat(AudioQuality.Highest, AudioCodec.Auto)
        assertEquals("https://example.com/original", selected?.url)
    }

    @Test
    fun prefersStereoOverSurroundForMusic() {
        val stereoOpus = format(251, "audio/webm; codecs=\"opus\"", 148_000, 132_000, channels = 2)
        val surroundAac = format(258, "audio/mp4; codecs=\"mp4a.40.2\"", 384_000, 384_000, channels = 6)

        val selected = StreamingData(adaptiveFormats = listOf(stereoOpus, surroundAac))
            .bestAudioFormat(AudioQuality.Highest, AudioCodec.Auto)
        assertEquals(251, selected?.itag)
    }

    @Test
    fun respectsMediumAndLowQualityTiersAndCodecPreference() {
        val formats = listOf(
            format(599, "audio/mp4; codecs=\"mp4a.40.5\"", 32_000, 31_000, sampleRate = 22_050),
            format(600, "audio/webm; codecs=\"opus\"", 37_000, 34_000, sampleRate = 48_000),
            format(139, "audio/mp4; codecs=\"mp4a.40.5\"", 50_000, 48_800, sampleRate = 22_050),
            format(249, "audio/webm; codecs=\"opus\"", 55_000, 51_000, sampleRate = 48_000),
            format(250, "audio/webm; codecs=\"opus\"", 75_000, 67_000, sampleRate = 48_000),
            format(140, "audio/mp4; codecs=\"mp4a.40.2\"", 130_500, 129_500, sampleRate = 44_100),
            format(251, "audio/webm; codecs=\"opus\"", 148_000, 132_000, sampleRate = 48_000),
        )
        val data = StreamingData(adaptiveFormats = formats)

        assertEquals(251, data.bestAudioFormat(AudioQuality.Highest, AudioCodec.Auto)?.itag)
        assertEquals(140, data.bestAudioFormat(AudioQuality.Highest, AudioCodec.AAC)?.itag)
        assertEquals(250, data.bestAudioFormat(AudioQuality.Medium, AudioCodec.Auto)?.itag)
        assertEquals(140, data.bestAudioFormat(AudioQuality.Medium, AudioCodec.AAC)?.itag)
        assertEquals(249, data.bestAudioFormat(AudioQuality.Low, AudioCodec.Opus)?.itag)
        assertEquals(139, data.bestAudioFormat(AudioQuality.Low, AudioCodec.AAC)?.itag)
    }

    @Test
    fun extractsAccurateRelativeLoudnessDb() {
        val fmt = format(251, "audio/webm; codecs=\"opus\"", 148_000, loudnessDb = 5.71)
        val responseWithFormatLoudness = PlayerResponse(
            playerConfig = PlayerConfig(
                audioConfig = PlayerConfig.AudioConfig(
                    perceptualLoudnessDb = -8.29,
                    loudnessTargetLkfs = -14.0
                )
            ),
            streamingData = StreamingData(adaptiveFormats = listOf(fmt))
        )
        val loudness = responseWithFormatLoudness.effectiveLoudnessDb(fmt)
        assertNotNull(loudness)
        assertEquals(5.71f, loudness!!, 0.01f)

        // Fallback to audioConfig perceptualLoudnessDb - loudnessTargetLkfs when format loudness is null
        val fmtNoLoudness = format(251, "audio/webm; codecs=\"opus\"", 148_000, loudnessDb = null)
        val configLoudness = responseWithFormatLoudness.effectiveLoudnessDb(fmtNoLoudness)
        assertNotNull(configLoudness)
        assertEquals(5.71f, configLoudness!!, 0.01f)
    }
}
