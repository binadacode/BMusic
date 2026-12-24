package it.vfsfitvnm.vimusic.service

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Wraps an HTTP [DataSource] and splits large or open-ended upstream requests into
 * fixed-size HTTP Range requests (default 512 KiB) while reporting the true full
 * resource length back to [androidx.media3.datasource.cache.CacheDataSource] and ExoPlayer.
 *
 * This avoids YouTube's severe throttling on un-ranged/open-ended requests without
 * truncating sequential containers (like fragmented MP4 / AAC) at the first chunk boundary.
 */
class ChunkedDataSource(
    private val upstream: DataSource,
    private val chunkSize: Long = DEFAULT_CHUNK_SIZE,
    private val onUpstreamError: ((videoId: String?, error: IOException) -> Unit)? = null
) : DataSource {

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkSize: Long = DEFAULT_CHUNK_SIZE,
        private val onUpstreamError: ((videoId: String?, error: IOException) -> Unit)? = null
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedDataSource(upstreamFactory.createDataSource(), chunkSize, onUpstreamError)
    }

    private var originalDataSpec: DataSpec? = null
    private var currentPosition: Long = 0L
    private var remainingRequested: Long = 0L
    private var totalResourceLength: Long = C.LENGTH_UNSET.toLong()
    private var isChunked: Boolean = false
    private var upstreamOpen: Boolean = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        originalDataSpec = dataSpec
        currentPosition = dataSpec.position
        remainingRequested = dataSpec.length
        totalResourceLength = C.LENGTH_UNSET.toLong()
        isChunked = false

        if (dataSpec.length != C.LENGTH_UNSET.toLong() && dataSpec.length <= chunkSize) {
            val opened = try {
                upstream.open(dataSpec)
            } catch (e: IOException) {
                onUpstreamError?.invoke(dataSpec.key, e)
                throw e
            }
            upstreamOpen = true
            return opened
        }

        val firstChunkLength = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            chunkSize
        } else {
            minOf(chunkSize, dataSpec.length)
        }

        val firstSpec = dataSpec.subrange(0L, firstChunkLength)

        val openedLength = try {
            upstream.open(firstSpec)
        } catch (e: IOException) {
            onUpstreamError?.invoke(dataSpec.key, e)
            throw e
        }
        upstreamOpen = true

        totalResourceLength = parseTotalLengthFromContentRange(upstream.responseHeaders)

        return when {
            totalResourceLength != C.LENGTH_UNSET.toLong() -> {
                isChunked = true
                val available = (totalResourceLength - dataSpec.position).coerceAtLeast(0L)
                if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                    available
                } else {
                    minOf(dataSpec.length, available)
                }
            }

            openedLength == firstChunkLength -> {
                isChunked = true
                dataSpec.length
            }

            else -> {
                isChunked = false
                openedLength
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0

        while (true) {
            if (!upstreamOpen) return C.RESULT_END_OF_INPUT

            val bytesRead = try {
                upstream.read(buffer, offset, length)
            } catch (e: IOException) {
                onUpstreamError?.invoke(originalDataSpec?.key, e)
                throw e
            }
            if (bytesRead != C.RESULT_END_OF_INPUT) {
                currentPosition += bytesRead
                if (remainingRequested != C.LENGTH_UNSET.toLong()) {
                    remainingRequested = (remainingRequested - bytesRead).coerceAtLeast(0L)
                }
                return bytesRead
            }

            if (!isChunked) return C.RESULT_END_OF_INPUT
            if (remainingRequested == 0L) return C.RESULT_END_OF_INPUT
            if (totalResourceLength != C.LENGTH_UNSET.toLong() && currentPosition >= totalResourceLength) {
                return C.RESULT_END_OF_INPUT
            }

            closeUpstream()

            var nextChunkLength = chunkSize
            if (remainingRequested != C.LENGTH_UNSET.toLong()) {
                nextChunkLength = minOf(nextChunkLength, remainingRequested)
            }
            if (totalResourceLength != C.LENGTH_UNSET.toLong()) {
                nextChunkLength = minOf(nextChunkLength, totalResourceLength - currentPosition)
            }
            if (nextChunkLength <= 0L) return C.RESULT_END_OF_INPUT

            val spec = originalDataSpec ?: return C.RESULT_END_OF_INPUT
            val nextSpec = spec.subrange(currentPosition - spec.position, nextChunkLength)

            try {
                upstream.open(nextSpec)
                upstreamOpen = true
                if (totalResourceLength == C.LENGTH_UNSET.toLong()) {
                    totalResourceLength = parseTotalLengthFromContentRange(upstream.responseHeaders)
                }
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                if (e.responseCode == 416) {
                    return C.RESULT_END_OF_INPUT
                }
                onUpstreamError?.invoke(spec.key, e)
                throw e
            } catch (e: IOException) {
                onUpstreamError?.invoke(spec.key, e)
                throw e
            }
        }
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        try {
            closeUpstream()
        } finally {
            originalDataSpec = null
            isChunked = false
            totalResourceLength = C.LENGTH_UNSET.toLong()
            remainingRequested = 0L
        }
    }

    private fun closeUpstream() {
        if (upstreamOpen) {
            upstreamOpen = false
            upstream.close()
        }
    }

    companion object {
        const val DEFAULT_CHUNK_SIZE = 512 * 1024L

        internal fun parseTotalLengthFromContentRange(headers: Map<String, List<String>>): Long {
            val headerValue = headers.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value
                ?.firstOrNull()
                ?: return C.LENGTH_UNSET.toLong()

            val slashIndex = headerValue.lastIndexOf('/')
            if (slashIndex == -1 || slashIndex + 1 >= headerValue.length) {
                return C.LENGTH_UNSET.toLong()
            }

            return headerValue.substring(slashIndex + 1).trim().toLongOrNull()
                ?.takeIf { it > 0L }
                ?: C.LENGTH_UNSET.toLong()
        }
    }
}
