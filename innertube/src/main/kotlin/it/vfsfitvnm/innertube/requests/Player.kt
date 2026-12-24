package it.vfsfitvnm.innertube.requests

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.http.path
import io.ktor.utils.io.CancellationException
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.AudioCodec
import it.vfsfitvnm.innertube.models.AudioQuality
import it.vfsfitvnm.innertube.models.Context
import it.vfsfitvnm.innertube.models.PlayerResponse
import it.vfsfitvnm.innertube.models.bodies.PlayerBody
import it.vfsfitvnm.innertube.utils.runCatchingNonCancellable
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

private const val playerHost = "www.youtube.com"
private const val iosApiKey = "AIzaSyB-63vPrdThhKuerbB2N_l7Kwwcxj6yUAc"
private const val playerMask = "playabilityStatus(status,reason),playerConfig.audioConfig,streamingData(adaptiveFormats,expiresInSeconds),videoDetails(videoId,title,author,lengthSeconds)"
private const val probeDeepOffsetBytes = 1024L * 1024L
private const val visitorDataTtlMs = 30L * 60L * 1000L

// Ordered by reliability: VISIONOS streams are unrestricted when a valid
// visitorData is supplied, ANDROID_VR streams don't require a poToken and
// aren't throttled for most content, IOS and ANDROID are last resorts.
internal val playerContexts = listOf(Context.VisionOs, Context.AndroidVr, Context.Ios, Context.Android)

// Dedicated client without Innertube's defaultRequest headers/query params so
// googlevideo.com probes match ExoPlayer's actual HTTP requests.
private val streamProbeClient = HttpClient(OkHttp) {
    expectSuccess = false
}

@Serializable
private data class AttGetBody(
    val context: Context,
    val engagementType: String = "ENGAGEMENT_TYPE_UNBOUND"
)

@Serializable
private data class AttGetResponse(
    val responseContext: ResponseContext? = null
) {
    @Serializable
    data class ResponseContext(
        val visitorData: String? = null
    )
}

@Volatile
private var cachedVisitorData: String? = null

@Volatile
private var cachedVisitorDataFetchedAtMs: Long = 0L

class StreamRejectedException(val statusCode: Int) :
    IOException("YouTube rejected the audio stream (HTTP $statusCode)")

fun Innertube.invalidateVisitorData() {
    cachedVisitorData = null
    cachedVisitorDataFetchedAtMs = 0L
}

private fun Throwable.isOfflineError(): Boolean =
    generateSequence(this) { it.cause }.any {
        it is UnknownHostException || it is UnresolvedAddressException
    }

internal suspend fun Innertube.fetchVisitorData(refresh: Boolean = false): String? {
    val now = System.currentTimeMillis()
    if (!refresh && now - cachedVisitorDataFetchedAtMs < visitorDataTtlMs) {
        cachedVisitorData?.let { return it }
    }

    return try {
        client.post {
            url {
                protocol = URLProtocol.HTTPS
                host = playerHost
                path("youtubei", "v1", "att", "get")
            }
            clientHeaders(Context.Android.client)
            setBody(AttGetBody(context = Context.Android))
        }.body<AttGetResponse>()
            .responseContext
            ?.visitorData
            ?.also {
                cachedVisitorData = it
                cachedVisitorDataFetchedAtMs = System.currentTimeMillis()
            }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

internal suspend fun Innertube.requestPlayer(body: PlayerBody, context: Context): PlayerResponse =
    client.post {
        url {
            protocol = URLProtocol.HTTPS
            host = playerHost
            path("youtubei", "v1", "player")
        }
        if (context == Context.Ios) {
            headers.remove("X-Goog-Api-Key")
            header("X-Goog-Api-Key", iosApiKey)
        }
        context.client.visitorData?.let {
            headers.remove("X-YouTube-Visitor-Data")
            header("X-YouTube-Visitor-Data", it)
        }
        clientHeaders(context.client)
        setBody(body.copy(context = context))
        mask(playerMask)
    }.body()

private sealed class ProbeResult {
    object Ok : ProbeResult()
    data class Rejected(val statusCode: Int) : ProbeResult()
    object Offline : ProbeResult()
    object TransientFailure : ProbeResult()
}

private suspend fun probeStreamUrlAtOffset(
    url: String,
    userAgent: String?,
    offset: Long
): Int = streamProbeClient.prepareGet(url) {
    userAgent?.let { header(HttpHeaders.UserAgent, it) }
    header(HttpHeaders.Range, "bytes=$offset-$offset")
}.execute { response ->
    response.status.value
}

private suspend fun probeStreamUrl(
    url: String,
    userAgent: String?,
    contentLength: Long? = null
): ProbeResult = try {
    // Clients like IOS/ANDROID often allow the first 1 MiB and return 403 past it.
    // Probe past 1 MiB when the track is longer than 1 MiB.
    val offset = if (contentLength != null && contentLength > probeDeepOffsetBytes) {
        probeDeepOffsetBytes
    } else {
        0L
    }
    var status = probeStreamUrlAtOffset(url, userAgent, offset)
    if (status == 416 && offset > 0L) {
        status = probeStreamUrlAtOffset(url, userAgent, 0L)
    }
    when (status) {
        in 200..299 -> ProbeResult.Ok
        403, 404, 410 -> ProbeResult.Rejected(status)
        else -> ProbeResult.TransientFailure
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    if (e.isOfflineError()) ProbeResult.Offline else ProbeResult.TransientFailure
}

data class PlayerStream(
    val response: PlayerResponse,
    val context: Context,
    val format: PlayerResponse.StreamingData.AdaptiveFormat?
)

suspend fun Innertube.player(
    body: PlayerBody,
    audioQuality: AudioQuality = AudioQuality.Highest,
    audioCodec: AudioCodec = AudioCodec.Auto,
    preferredItag: Int? = null,
    preferredContentLength: Long? = null
) = runCatchingNonCancellable {
    var rejected: PlayerStream? = null
    var unverifiedStream: PlayerStream? = null
    var rejectedStatusCode: Int? = null
    var failure: Exception? = null

    for (context in playerContexts) {
        val maxAttempts = if (context == Context.VisionOs) 2 else 1

        for (attempt in 1..maxAttempts) {
            val effectiveContext = if (context == Context.VisionOs) {
                context.copy(
                    client = context.client.copy(
                        visitorData = fetchVisitorData(refresh = attempt > 1)
                    )
                )
            } else {
                context
            }

            val response = try {
                requestPlayer(body, effectiveContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e.isOfflineError()) throw e
                failure = e
                null
            } ?: continue

            val ranked = response.streamingData
                ?.rankedAudioFormats(audioQuality, audioCodec)
                .orEmpty()

            val candidates = if (preferredItag != null || preferredContentLength != null) {
                val exactMatches = ranked.filter { format ->
                    (preferredItag == null || format.itag == preferredItag) &&
                        (preferredContentLength == null || format.contentLength == preferredContentLength)
                }
                val itagMatches = if (preferredItag != null) {
                    ranked.filter { it.itag == preferredItag && it !in exactMatches }
                } else {
                    emptyList()
                }
                val lengthMatches = if (preferredContentLength != null) {
                    ranked.filter {
                        it.contentLength == preferredContentLength &&
                            it !in exactMatches &&
                            it !in itagMatches
                    }
                } else {
                    emptyList()
                }
                val matched = exactMatches + itagMatches + lengthMatches
                matched + ranked.filterNot { it in matched }
            } else {
                ranked
            }

            if (response.playabilityStatus?.status == "OK" && candidates.isNotEmpty()) {
                // Some IPs/videos/stale visitorData get URLs that are rejected by
                // googlevideo (403) right away or after 1 MiB. On VISIONOS attempt 1,
                // probe only the top/preferred candidate first so a stale visitorData
                // gets refreshed before falling back to a different codec/itag.
                val formatsToProbe = if (attempt < maxAttempts) {
                    candidates.take(1)
                } else {
                    candidates.take(3)
                }
                var sawTransientProbeFailure = false
                for (format in formatsToProbe) {
                    val url = format.url ?: continue
                    when (val probe = probeStreamUrl(url, effectiveContext.client.userAgent, format.contentLength)) {
                        ProbeResult.Ok -> {
                            return@runCatchingNonCancellable PlayerStream(response, effectiveContext, format)
                        }

                        is ProbeResult.Rejected -> {
                            if (rejectedStatusCode == null) {
                                rejectedStatusCode = probe.statusCode
                            }
                        }

                        ProbeResult.Offline -> {
                            throw UnknownHostException("Unable to reach audio stream host")
                        }

                        ProbeResult.TransientFailure -> {
                            sawTransientProbeFailure = true
                        }
                    }
                }
                if (sawTransientProbeFailure && unverifiedStream == null) {
                    unverifiedStream = PlayerStream(response, effectiveContext, candidates.first())
                }
            } else {
                if (rejected == null) {
                    rejected = PlayerStream(response, effectiveContext, candidates.firstOrNull())
                }
                // Only spend a second VisionOS attempt refreshing visitorData when the
                // rejection could plausibly be visitorData/session related.
                if (response.playabilityStatus?.status != "LOGIN_REQUIRED") {
                    break
                }
            }
        }
    }

    unverifiedStream?.let { return@runCatchingNonCancellable it }
    rejectedStatusCode?.let { throw StreamRejectedException(it) }
    rejected?.let { return@runCatchingNonCancellable it }

    throw failure ?: error("No player response")
}
