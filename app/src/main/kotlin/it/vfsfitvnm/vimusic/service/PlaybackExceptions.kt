package it.vfsfitvnm.vimusic.service

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import it.vfsfitvnm.innertube.requests.StreamRejectedException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException

class PlayableFormatNotFoundException : PlaybackException(null, null, ERROR_CODE_REMOTE_ERROR)

class UnplayableException(val reason: String? = null) :
    PlaybackException(reason, null, ERROR_CODE_REMOTE_ERROR)

class LoginRequiredException(val reason: String? = null) :
    PlaybackException(reason, null, ERROR_CODE_REMOTE_ERROR)

class VideoIdMismatchException : PlaybackException(null, null, ERROR_CODE_REMOTE_ERROR)

class StreamFormatMismatchException :
    PlaybackException(null, null, ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)

data class PlaybackErrorInfo(
    val message: String,
    val detail: String? = null
)

fun PlaybackException.toUserFriendlyMessage(): String = toPlaybackErrorInfo().message

fun PlaybackException.toPlaybackErrorInfo(): PlaybackErrorInfo {
    val causes = generateSequence<Throwable>(this) { it.cause }.toList()

    causes.firstNotNullOfOrNull { it as? StreamFormatMismatchException }?.let {
        return PlaybackErrorInfo(
            message = "Cached audio format mismatch",
            detail = "Cache was cleared · Tap to retry"
        )
    }

    causes.firstNotNullOfOrNull { it as? PlayableFormatNotFoundException }?.let {
        return PlaybackErrorInfo(
            message = "Couldn't find a playable audio format for this song",
            detail = "NO_PLAYABLE_FORMAT · Tap to retry"
        )
    }

    causes.firstNotNullOfOrNull { it as? UnplayableException }?.let { e ->
        val reason = e.reason?.trim()?.takeIf { it.isNotEmpty() }
        return PlaybackErrorInfo(
            message = reason ?: "This song is unavailable or has been removed from YouTube",
            detail = "UNPLAYABLE · Tap to retry"
        )
    }

    causes.firstNotNullOfOrNull { it as? LoginRequiredException }?.let { e ->
        val reason = e.reason?.trim()?.takeIf { it.isNotEmpty() }
        return PlaybackErrorInfo(
            message = reason ?: "YouTube requires sign-in or age verification for this song",
            detail = "LOGIN_REQUIRED · Tap to retry"
        )
    }

    causes.firstNotNullOfOrNull { it as? VideoIdMismatchException }?.let {
        return PlaybackErrorInfo(
            message = "YouTube returned a different song than requested",
            detail = "VIDEO_ID_MISMATCH · Tap to retry"
        )
    }

    causes.firstNotNullOfOrNull { it as? StreamRejectedException }?.let { e ->
        val message = when (e.statusCode) {
            403 -> "YouTube denied access to the audio stream (HTTP 403)"
            404, 410 -> "Audio stream not found or expired (HTTP ${e.statusCode})"
            else -> "Audio server rejected stream (HTTP ${e.statusCode})"
        }
        return PlaybackErrorInfo(
            message = message,
            detail = "HTTP ${e.statusCode} · $errorCodeName · Tap to retry"
        )
    }

    causes.firstNotNullOfOrNull { it as? HttpDataSource.InvalidResponseCodeException }?.let { e ->
        val message = when (e.responseCode) {
            403 -> "YouTube denied access to the audio stream (HTTP 403)"
            404, 410 -> "Audio stream not found or expired (HTTP ${e.responseCode})"
            416 -> "Cached audio byte range was rejected (HTTP 416)"
            429 -> "Rate limited by YouTube (HTTP 429). Wait a moment and retry"
            in 500..599 -> "YouTube server error (HTTP ${e.responseCode})"
            else -> "Audio server returned HTTP ${e.responseCode}"
        }
        return PlaybackErrorInfo(
            message = message,
            detail = "HTTP ${e.responseCode} · $errorCodeName · Tap to retry"
        )
    }

    causes.firstOrNull { it is UnknownHostException || it is UnresolvedAddressException }?.let {
        return PlaybackErrorInfo(
            message = "No internet connection or DNS lookup failed",
            detail = "$errorCodeName · Tap to retry"
        )
    }

    causes.firstOrNull { it is SocketTimeoutException }?.let {
        return PlaybackErrorInfo(
            message = "Connection timed out while loading audio",
            detail = "$errorCodeName · Tap to retry"
        )
    }

    causes.firstOrNull { it is ConnectException }?.let {
        return PlaybackErrorInfo(
            message = "Couldn't connect to YouTube audio servers",
            detail = "$errorCodeName · Tap to retry"
        )
    }

    causes.firstOrNull { it is SSLException }?.let {
        return PlaybackErrorInfo(
            message = "Secure connection (SSL) to YouTube failed",
            detail = "$errorCodeName · Tap to retry"
        )
    }

    causes.firstOrNull { it is HttpDataSource.CleartextNotPermittedException }?.let {
        return PlaybackErrorInfo(
            message = "Unencrypted HTTP audio stream was blocked by Android",
            detail = "$errorCodeName · Tap to retry"
        )
    }

    causes.firstOrNull { it is HttpDataSource.HttpDataSourceException }?.let {
        return PlaybackErrorInfo(
            message = "Network connection was interrupted while streaming",
            detail = "$errorCodeName · Tap to retry"
        )
    }

    val rootCauseMessage = causes
        .asReversed()
        .mapNotNull { it.message?.trim()?.takeIf(String::isNotEmpty) }
        .firstOrNull { !it.equals("Source error", ignoreCase = true) }
        ?.let { if (it.length > 90) it.take(87) + "..." else it }

    val message = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "Network connection failed"
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Connection timed out"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "YouTube rejected the audio stream"
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> "Cached audio range is out of bounds"
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Audio stream could not be found"
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "Permission denied while reading audio"
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "Unencrypted HTTP stream is not permitted"
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> "Server returned an invalid audio content type"
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> "Unsupported or corrupted audio stream"
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "Corrupted audio stream data"
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> "This device couldn't decode the audio format"
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> "Audio output failed on this device"
        PlaybackException.ERROR_CODE_TIMEOUT -> "Playback timed out"
        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> "Audio stream fell behind live window"
        PlaybackException.ERROR_CODE_REMOTE_ERROR -> rootCauseMessage ?: "YouTube failed to return a playable stream"
        else -> rootCauseMessage ?: "Playback failed ($errorCodeName)"
    }

    val detail = buildString {
        append(errorCodeName)
        if (rootCauseMessage != null && rootCauseMessage != message) {
            append(": ")
            append(rootCauseMessage)
        }
        append(" · Tap to retry")
    }

    return PlaybackErrorInfo(message = message, detail = detail)
}
