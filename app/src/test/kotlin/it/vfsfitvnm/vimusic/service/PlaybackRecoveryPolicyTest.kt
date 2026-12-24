package it.vfsfitvnm.vimusic.service

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.Loader
import it.vfsfitvnm.innertube.requests.StreamRejectedException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryPolicyTest {

    @Suppress("DEPRECATION")
    private fun dummyDataSpec(key: String = "video123"): DataSpec =
        DataSpec(Uri.EMPTY, 0L, C.LENGTH_UNSET.toLong(), key)

    private fun httpStatusException(code: Int): HttpDataSource.InvalidResponseCodeException =
        HttpDataSource.InvalidResponseCodeException(
            code,
            "HTTP $code",
            null,
            emptyMap(),
            dummyDataSpec(),
            ByteArray(0)
        )

    private fun playbackException(
        errorCode: Int,
        cause: Throwable? = null
    ): PlaybackException = PlaybackException("test", cause, errorCode)

    // --- Layer 1: PlaybackLoadErrorHandlingPolicy ---

    @Test
    fun loadPolicyRetriesRefreshableHttpOnceThenStops() {
        for (code in listOf(403, 404, 410)) {
            val err = httpStatusException(code)
            assertEquals(
                "HTTP $code should retry once quickly",
                PlaybackLoadErrorHandlingPolicy.REFRESHABLE_HTTP_RETRY_DELAY_MS,
                PlaybackLoadErrorHandlingPolicy.computeRetryDelayMs(err, errorCount = 1)
            )
            assertEquals(
                "HTTP $code must not do pointless 2nd retry",
                C.TIME_UNSET,
                PlaybackLoadErrorHandlingPolicy.computeRetryDelayMs(err, errorCount = 2)
            )
        }
    }

    @Test
    fun loadPolicyNeverRetriesRateLimitOfflineRejectedOrPermanentErrors() {
        val nonRetryable = listOf<IOException>(
            httpStatusException(429),
            httpStatusException(400),
            httpStatusException(401),
            httpStatusException(416),
            StreamRejectedException(403),
            UnknownHostException("offline"),
            HttpDataSource.HttpDataSourceException(
                UnknownHostException("dns"),
                dummyDataSpec(),
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            ),
            HttpDataSource.HttpDataSourceException(
                IOException("dns", UnresolvedAddressException()),
                dummyDataSpec(),
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            ),
            SSLException("tls failure"),
            HttpDataSource.CleartextNotPermittedException(IOException("cleartext"), dummyDataSpec()),
            ParserException.createForMalformedContainer("corrupt", null),
            Loader.UnexpectedLoaderException(UnplayableException("removed")),
            DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        )

        for (error in nonRetryable) {
            assertEquals(
                "Expected no retry for ${error::class.java.simpleName} (${error.message})",
                C.TIME_UNSET,
                PlaybackLoadErrorHandlingPolicy.computeRetryDelayMs(error, errorCount = 1)
            )
        }
    }

    @Test
    fun loadPolicyRetriesTransientIoAndServerErrorsUpToTwoTimes() {
        val transientErrors = listOf<IOException>(
            httpStatusException(500),
            httpStatusException(503),
            httpStatusException(408),
            SocketTimeoutException("timeout"),
            ConnectException("connection reset"),
            HttpDataSource.HttpDataSourceException(
                IOException("interrupted"),
                dummyDataSpec(),
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSource.HttpDataSourceException.TYPE_READ
            )
        )

        for (error in transientErrors) {
            assertEquals(1_000L, PlaybackLoadErrorHandlingPolicy.computeRetryDelayMs(error, errorCount = 1))
            assertEquals(2_000L, PlaybackLoadErrorHandlingPolicy.computeRetryDelayMs(error, errorCount = 2))
            assertEquals(C.TIME_UNSET, PlaybackLoadErrorHandlingPolicy.computeRetryDelayMs(error, errorCount = 3))
        }
    }

    // --- Layer 2: PlaybackRecoveryTracker ---

    @Test
    fun trackerNeverRetriesPermanentOfflineOrRateLimitedErrors() {
        val tracker = PlaybackRecoveryTracker()
        val nonRecoverable = listOf(
            UnplayableException("Video unavailable"),
            LoginRequiredException("Sign in"),
            PlayableFormatNotFoundException(),
            VideoIdMismatchException(),
            playbackException(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, StreamRejectedException(403)),
            playbackException(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, UnknownHostException()),
            playbackException(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpStatusException(429)),
            playbackException(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpStatusException(401)),
            playbackException(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, SSLException("ssl")),
            playbackException(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED),
            playbackException(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)
        )

        for (error in nonRecoverable) {
            assertNull(
                "Expected no player-level recovery for ${error::class.java.simpleName} / ${error.errorCodeName}",
                tracker.decide(
                    currentMediaId = "songA",
                    error = error,
                    hasCachedSpans = true,
                    alreadyRefreshedUrl = false,
                    playWhenReady = true,
                    currentPositionMs = 30_000L
                )
            )
        }
    }

    @Test
    fun trackerSkips403WhenLayer1AlreadyRefreshedUrl() {
        val tracker = PlaybackRecoveryTracker()
        val error403 = playbackException(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusException(403)
        )

        assertNull(
            tracker.decide(
                currentMediaId = "songA",
                error = error403,
                hasCachedSpans = true,
                alreadyRefreshedUrl = true,
                playWhenReady = true,
                currentPositionMs = 45_000L
            )
        )
    }

    @Test
    fun trackerAllowsFormatMismatchAfter403WithoutDeadlocking() {
        val tracker = PlaybackRecoveryTracker()
        val error403 = playbackException(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusException(403)
        )
        val firstAction = tracker.decide(
            currentMediaId = "songA",
            error = error403,
            hasCachedSpans = true,
            alreadyRefreshedUrl = false,
            playWhenReady = true,
            currentPositionMs = 45_000L
        )
        assertNotNull(firstAction)
        assertEquals(RecoveryCategory.REFRESHABLE_HTTP, firstAction!!.category)
        assertTrue(firstAction.clearStreamSource)
        assertTrue(firstAction.invalidateVisitorData)
        assertFalse(firstAction.evictCache)

        val mismatchAction = tracker.decide(
            currentMediaId = "songA",
            error = StreamFormatMismatchException(),
            hasCachedSpans = false,
            alreadyRefreshedUrl = true,
            playWhenReady = true,
            currentPositionMs = 45_000L
        )
        assertNotNull("Format mismatch after 403 must still recover", mismatchAction)
        assertEquals(RecoveryCategory.FORMAT_MISMATCH, mismatchAction!!.category)
        assertEquals(0L, mismatchAction.delayMs)
        assertFalse("Must preserve freshly resolved replacement URL", mismatchAction.clearStreamSource)
        assertFalse(mismatchAction.evictCache)

        // Third failure is hard-capped to prevent loops.
        assertNull(
            tracker.decide(
                currentMediaId = "songA",
                error = playbackException(
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                    SocketTimeoutException("timeout")
                ),
                hasCachedSpans = false,
                alreadyRefreshedUrl = true,
                playWhenReady = true,
                currentPositionMs = 45_000L
            )
        )
    }

    @Test
    fun trackerOnlyRetriesCorruptContainerWhenCacheHadData() {
        val tracker = PlaybackRecoveryTracker()
        val malformed = playbackException(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)

        assertNull(
            "Do not pointlessly retry malformed stream when cache was empty",
            tracker.decide(
                currentMediaId = "songUncached",
                error = malformed,
                hasCachedSpans = false,
                alreadyRefreshedUrl = false,
                playWhenReady = true,
                currentPositionMs = 0L
            )
        )

        val cachedAction = tracker.decide(
            currentMediaId = "songCached",
            error = malformed,
            hasCachedSpans = true,
            alreadyRefreshedUrl = false,
            playWhenReady = true,
            currentPositionMs = 10_000L
        )
        assertNotNull(cachedAction)
        assertEquals(RecoveryCategory.CORRUPT_CACHE, cachedAction!!.category)
        assertTrue(cachedAction.evictCache)
        assertTrue(cachedAction.clearStreamSource)
    }

    @Test
    fun trackerRespectsPlayWhenReadyForTransientErrors() {
        val tracker = PlaybackRecoveryTracker()
        val drop = playbackException(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            HttpDataSource.HttpDataSourceException(
                IOException("interrupted"),
                dummyDataSpec(),
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSource.HttpDataSourceException.TYPE_READ
            )
        )

        assertNull(
            "Do not auto-retry transient stream error while paused",
            tracker.decide(
                currentMediaId = "songA",
                error = drop,
                hasCachedSpans = true,
                alreadyRefreshedUrl = false,
                playWhenReady = false,
                currentPositionMs = 20_000L
            )
        )

        val playingAction = tracker.decide(
            currentMediaId = "songA",
            error = drop,
            hasCachedSpans = true,
            alreadyRefreshedUrl = false,
            playWhenReady = true,
            currentPositionMs = 20_000L
        )
        assertNotNull(playingAction)
        assertEquals(RecoveryCategory.TRANSIENT_STREAM, playingAction!!.category)
        assertTrue(playingAction.delayMs > 0L)
    }

    @Test
    fun trackerPreventsCacheLoopAndResetsOnlyAfterSustainedProgress() {
        var nowMs = 100_000L
        val tracker = PlaybackRecoveryTracker(clockMs = { nowMs })
        val error403 = playbackException(
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            httpStatusException(403)
        )

        assertNotNull(
            tracker.decide("mix1", error403, hasCachedSpans = true, alreadyRefreshedUrl = false, playWhenReady = true, currentPositionMs = 10_000L)
        )

        // Immediate STATE_READY from local cache 2 seconds later at same position must NOT reset budget.
        nowMs += 2_000L
        assertFalse(tracker.onPlaybackHealthy("mix1", isPlaying = true, currentPositionMs = 11_000L))
        assertNull(
            tracker.decide("mix1", error403, hasCachedSpans = true, alreadyRefreshedUrl = false, playWhenReady = true, currentPositionMs = 11_000L)
        )

        // After > 60s of real time AND > 15s of playback progress, budget resets for long tracks.
        nowMs += PlaybackRecoveryTracker.HEALTHY_RESET_WINDOW_MS
        assertTrue(tracker.onPlaybackHealthy("mix1", isPlaying = true, currentPositionMs = 40_000L))
        assertNotNull(
            tracker.decide("mix1", error403, hasCachedSpans = true, alreadyRefreshedUrl = false, playWhenReady = true, currentPositionMs = 40_000L)
        )
    }

    // --- ChunkedDataSource error callback & error messaging ---

    @Test
    fun chunkedDataSourceReports403OnOpenAndNextChunkRead() {
        val reported = mutableListOf<Pair<String?, Int>>()
        val failingOpenUpstream = object : FakeUpstreamDataSource() {
            override fun open(dataSpec: DataSpec): Long {
                throw httpStatusException(403)
            }
        }
        val ds = ChunkedDataSource(
            upstream = failingOpenUpstream,
            chunkSize = 4L,
            onUpstreamError = { id, err ->
                val code = (err as? HttpDataSource.InvalidResponseCodeException)?.responseCode ?: -1
                reported.add(id to code)
            }
        )

        try {
            ds.open(dummyDataSpec(key = "vidOpen403"))
        } catch (_: HttpDataSource.InvalidResponseCodeException) {
            // expected
        }
        assertEquals(listOf("vidOpen403" to 403), reported)

        // Second chunk fails with 416 -> clean EOF, should NOT trigger onUpstreamError.
        reported.clear()
        var openCount = 0
        val eofOnSecondChunk = object : FakeUpstreamDataSource() {
            private var served = false
            override fun open(dataSpec: DataSpec): Long {
                openCount++
                if (openCount == 1) {
                    served = false
                    return 4L
                }
                throw httpStatusException(416)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (served) return C.RESULT_END_OF_INPUT
                served = true
                return 4
            }
        }
        val dsEof = ChunkedDataSource(
            upstream = eofOnSecondChunk,
            chunkSize = 4L,
            onUpstreamError = { id, _ -> reported.add(id to 416) }
        )
        dsEof.open(dummyDataSpec(key = "vidEof416"))
        val buf = ByteArray(4)
        assertEquals(4, dsEof.read(buf, 0, 4))
        assertEquals(C.RESULT_END_OF_INPUT, dsEof.read(buf, 0, 4))
        assertTrue("HTTP 416 on chunk boundary is EOF, not an error", reported.isEmpty())

        // Second chunk fails with 403 -> MUST trigger onUpstreamError so stale URL is evicted.
        reported.clear()
        var openCount403 = 0
        val forbiddenOnSecondChunk = object : FakeUpstreamDataSource() {
            private var served = false
            override fun open(dataSpec: DataSpec): Long {
                openCount403++
                if (openCount403 == 1) {
                    served = false
                    return 4L
                }
                throw httpStatusException(403)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (served) return C.RESULT_END_OF_INPUT
                served = true
                return 4
            }
        }
        val dsMid403 = ChunkedDataSource(
            upstream = forbiddenOnSecondChunk,
            chunkSize = 4L,
            onUpstreamError = { id, err ->
                val code = (err as? HttpDataSource.InvalidResponseCodeException)?.responseCode ?: -1
                reported.add(id to code)
            }
        )
        dsMid403.open(dummyDataSpec(key = "vidMid403"))
        assertEquals(4, dsMid403.read(buf, 0, 4))
        var threw403 = false
        try {
            dsMid403.read(buf, 0, 4)
        } catch (_: HttpDataSource.InvalidResponseCodeException) {
            threw403 = true
        }
        assertTrue(threw403)
        assertEquals(listOf("vidMid403" to 403), reported)
    }

    @Test
    fun streamRejectedExceptionMapsToClearUserFriendlyMessage() {
        val error403 = playbackException(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            StreamRejectedException(403)
        )
        assertEquals(
            "YouTube denied access to the audio stream (HTTP 403)",
            error403.toPlaybackErrorInfo().message
        )

        val error410 = playbackException(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            StreamRejectedException(410)
        )
        assertEquals(
            "Audio stream not found or expired (HTTP 410)",
            error410.toPlaybackErrorInfo().message
        )
    }

    private open class FakeUpstreamDataSource : DataSource {
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long = 0L
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT
        override fun getUri(): Uri? = null
        override fun close() = Unit
    }
}
