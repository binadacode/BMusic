package it.vfsfitvnm.vimusic.service

import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import androidx.media3.exoplayer.upstream.Loader
import it.vfsfitvnm.innertube.requests.StreamRejectedException
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException

internal enum class RecoveryCategory {
    NONE,
    FORMAT_MISMATCH,
    CORRUPT_CACHE,
    REFRESHABLE_HTTP,
    TRANSIENT_STREAM
}

internal data class RecoveryAction(
    val category: RecoveryCategory,
    val delayMs: Long,
    val evictCache: Boolean,
    val clearStreamSource: Boolean,
    val invalidateVisitorData: Boolean
)

internal class PlaybackLoadErrorHandlingPolicy(
    private val onPrepareRetry: ((videoId: String?, exception: IOException, errorCount: Int) -> Unit)? = null
) : DefaultLoadErrorHandlingPolicy(MAX_TRANSIENT_RETRIES) {

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long {
        val delayMs = computeRetryDelayMs(
            exception = loadErrorInfo.exception,
            errorCount = loadErrorInfo.errorCount
        )
        if (delayMs != C.TIME_UNSET) {
            onPrepareRetry?.invoke(
                loadErrorInfo.loadEventInfo.dataSpec.key,
                loadErrorInfo.exception,
                loadErrorInfo.errorCount
            )
        }
        return delayMs
    }

    override fun getMinimumLoadableRetryCount(dataType: Int): Int = MAX_TRANSIENT_RETRIES

    companion object {
        internal const val REFRESHABLE_HTTP_RETRY_DELAY_MS = 500L
        internal const val MAX_REFRESHABLE_HTTP_RETRIES = 1
        internal const val MAX_TRANSIENT_RETRIES = 2

        internal fun computeRetryDelayMs(exception: IOException, errorCount: Int): Long {
            if (errorCount <= 0) return C.TIME_UNSET

            val causes = generateSequence<Throwable>(exception) { it.cause }.toList()

            if (causes.any {
                    it is ParserException ||
                        it is FileNotFoundException ||
                        it is HttpDataSource.CleartextNotPermittedException ||
                        it is Loader.UnexpectedLoaderException ||
                        it is StreamRejectedException ||
                        it is UnknownHostException ||
                        it is UnresolvedAddressException ||
                        it is SSLException ||
                        it is UnplayableException ||
                        it is LoginRequiredException ||
                        it is PlayableFormatNotFoundException ||
                        it is VideoIdMismatchException ||
                        it is StreamFormatMismatchException ||
                        (it is DataSourceException &&
                            it.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
                }
            ) {
                return C.TIME_UNSET
            }

            causes.firstNotNullOfOrNull { it as? HttpDataSource.InvalidResponseCodeException }?.let { httpError ->
                return when (httpError.responseCode) {
                    // Evict stale URL + visitorData once; if the fresh URL also rejects, stop.
                    403, 404, 410 -> if (errorCount <= MAX_REFRESHABLE_HTTP_RETRIES) {
                        REFRESHABLE_HTTP_RETRY_DELAY_MS
                    } else {
                        C.TIME_UNSET
                    }

                    // Transient server errors / request timeout: bounded backoff.
                    408, in 500..599 -> if (errorCount <= MAX_TRANSIENT_RETRIES) {
                        errorCount * 1_000L
                    } else {
                        C.TIME_UNSET
                    }

                    // 400, 401, 416, 429 and other 4xx: never hammer or retry same range.
                    else -> C.TIME_UNSET
                }
            }

            // Transient IO / socket drops / timeouts: retry up to 2 times with 1s, 2s backoff.
            return if (errorCount <= MAX_TRANSIENT_RETRIES) {
                errorCount * 1_000L
            } else {
                C.TIME_UNSET
            }
        }
    }
}

internal class PlaybackRecoveryTracker(
    private val clockMs: () -> Long = System::currentTimeMillis
) {
    private var mediaId: String? = null
    private var totalAttempts: Int = 0
    private var formatMismatchAttempts: Int = 0
    private var corruptCacheAttempts: Int = 0
    private var refreshableHttpAttempts: Int = 0
    private var transientStreamAttempts: Int = 0
    private var lastRecoveryAtMs: Long = 0L
    private var lastFailurePositionMs: Long = 0L

    fun onTrackChanged(newMediaId: String?) {
        if (mediaId != newMediaId) {
            reset(newMediaId)
        }
    }

    fun reset(newMediaId: String? = mediaId) {
        mediaId = newMediaId
        totalAttempts = 0
        formatMismatchAttempts = 0
        corruptCacheAttempts = 0
        refreshableHttpAttempts = 0
        transientStreamAttempts = 0
        lastRecoveryAtMs = 0L
        lastFailurePositionMs = 0L
    }

    /**
     * Resets the retry budget only after genuine sustained playback past the previous failure
     * position, preventing cache-assisted or 1-MiB-cliff infinite retry loops.
     */
    fun onPlaybackHealthy(
        currentMediaId: String?,
        isPlaying: Boolean,
        currentPositionMs: Long
    ): Boolean {
        if (!isPlaying || currentMediaId == null || currentMediaId != mediaId) return false
        if (totalAttempts == 0) return false

        val elapsedSinceRecovery = clockMs() - lastRecoveryAtMs
        val advancedBeyondFailure = currentPositionMs - lastFailurePositionMs >= HEALTHY_POSITION_ADVANCE_MS
        if (elapsedSinceRecovery >= HEALTHY_RESET_WINDOW_MS && advancedBeyondFailure) {
            reset(currentMediaId)
            return true
        }
        return false
    }

    fun decide(
        currentMediaId: String,
        error: PlaybackException,
        hasCachedSpans: Boolean,
        alreadyRefreshedUrl: Boolean,
        playWhenReady: Boolean,
        currentPositionMs: Long
    ): RecoveryAction? {
        if (mediaId != currentMediaId) {
            reset(currentMediaId)
        } else if (totalAttempts > 0 &&
            clockMs() - lastRecoveryAtMs >= HEALTHY_RESET_WINDOW_MS &&
            currentPositionMs - lastFailurePositionMs >= HEALTHY_POSITION_ADVANCE_MS
        ) {
            reset(currentMediaId)
        }

        if (totalAttempts >= MAX_TOTAL_ATTEMPTS) return null

        val category = classifyError(
            error = error,
            hasCachedSpans = hasCachedSpans,
            alreadyRefreshedUrl = alreadyRefreshedUrl,
            playWhenReady = playWhenReady
        )

        val action = when (category) {
            RecoveryCategory.NONE -> null

            RecoveryCategory.FORMAT_MISMATCH -> {
                if (formatMismatchAttempts >= 1) return null
                formatMismatchAttempts++
                RecoveryAction(
                    category = category,
                    delayMs = 0L,
                    evictCache = false, // ResolvingDataSource already evicted cache and stored the fresh URL
                    clearStreamSource = false,
                    invalidateVisitorData = false
                )
            }

            RecoveryCategory.CORRUPT_CACHE -> {
                if (corruptCacheAttempts >= 1) return null
                corruptCacheAttempts++
                RecoveryAction(
                    category = category,
                    delayMs = 500L,
                    evictCache = true,
                    clearStreamSource = true,
                    invalidateVisitorData = false
                )
            }

            RecoveryCategory.REFRESHABLE_HTTP -> {
                if (refreshableHttpAttempts >= 1) return null
                refreshableHttpAttempts++
                RecoveryAction(
                    category = category,
                    delayMs = 750L,
                    evictCache = false,
                    clearStreamSource = true,
                    invalidateVisitorData = true
                )
            }

            RecoveryCategory.TRANSIENT_STREAM -> {
                if (transientStreamAttempts >= 1) return null
                transientStreamAttempts++
                RecoveryAction(
                    category = category,
                    delayMs = 2_500L,
                    evictCache = false,
                    clearStreamSource = true,
                    invalidateVisitorData = false
                )
            }
        } ?: return null

        totalAttempts++
        lastRecoveryAtMs = clockMs()
        lastFailurePositionMs = currentPositionMs.coerceAtLeast(0L)
        return action
    }

    companion object {
        internal const val MAX_TOTAL_ATTEMPTS = 2
        internal const val HEALTHY_RESET_WINDOW_MS = 60_000L
        internal const val HEALTHY_POSITION_ADVANCE_MS = 15_000L

        internal fun classifyError(
            error: PlaybackException,
            hasCachedSpans: Boolean,
            alreadyRefreshedUrl: Boolean,
            playWhenReady: Boolean
        ): RecoveryCategory {
            val causes = generateSequence<Throwable>(error) { it.cause }.toList()

            if (causes.any { it is StreamFormatMismatchException }) {
                return RecoveryCategory.FORMAT_MISMATCH
            }

            // Never auto-retry permanent, offline, rate-limited, or already-exhausted errors.
            if (causes.any {
                    it is UnplayableException ||
                        it is LoginRequiredException ||
                        it is PlayableFormatNotFoundException ||
                        it is VideoIdMismatchException ||
                        it is StreamRejectedException ||
                        it is UnknownHostException ||
                        it is UnresolvedAddressException ||
                        it is SSLException ||
                        it is HttpDataSource.CleartextNotPermittedException
                }
            ) {
                return RecoveryCategory.NONE
            }

            causes.firstNotNullOfOrNull { it as? HttpDataSource.InvalidResponseCodeException }?.let { httpError ->
                return when (httpError.responseCode) {
                    416 -> RecoveryCategory.CORRUPT_CACHE
                    403, 404, 410 -> if (alreadyRefreshedUrl) {
                        RecoveryCategory.NONE
                    } else {
                        RecoveryCategory.REFRESHABLE_HTTP
                    }

                    408, in 500..599 -> if (playWhenReady) {
                        RecoveryCategory.TRANSIENT_STREAM
                    } else {
                        RecoveryCategory.NONE
                    }

                    // 429 rate limit, 400, 401, etc.
                    else -> RecoveryCategory.NONE
                }
            }

            if (error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) {
                return RecoveryCategory.CORRUPT_CACHE
            }

            when (error.errorCode) {
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
                PlaybackException.ERROR_CODE_DECODING_FAILED -> {
                    return if (hasCachedSpans) {
                        RecoveryCategory.CORRUPT_CACHE
                    } else {
                        RecoveryCategory.NONE
                    }
                }
            }

            if (!playWhenReady) return RecoveryCategory.NONE

            val isTransientIoCause = causes.any {
                it is SocketTimeoutException ||
                    it is ConnectException ||
                    it is HttpDataSource.HttpDataSourceException
            }
            if (isTransientIoCause) {
                return RecoveryCategory.TRANSIENT_STREAM
            }

            return when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_TIMEOUT -> RecoveryCategory.TRANSIENT_STREAM

                else -> RecoveryCategory.NONE
            }
        }
    }
}
