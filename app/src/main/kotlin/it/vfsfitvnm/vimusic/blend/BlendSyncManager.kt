package it.vfsfitvnm.vimusic.blend

import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.bodies.BrowseBody
import it.vfsfitvnm.innertube.models.bodies.SearchBody
import it.vfsfitvnm.innertube.requests.playlistPage
import it.vfsfitvnm.innertube.requests.searchPage
import it.vfsfitvnm.innertube.utils.from
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.DatabaseInitializer
import it.vfsfitvnm.vimusic.models.BlendRoom
import it.vfsfitvnm.vimusic.models.Song
import it.vfsfitvnm.vimusic.models.SongPlaylistMap
import it.vfsfitvnm.vimusic.models.TrackMatchCache
import it.vfsfitvnm.vimusic.utils.asMediaItem
import it.vfsfitvnm.vimusic.utils.completed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

data class BlendSyncSummary(
    val totalSongs: Int,
    val sharedSongs: Int,
    val contributorCount: Int,
    val unmatchedSpotifyTracks: Int,
    val emptySubmissions: List<String> = emptyList()
)

object BlendSyncManager {
    private val searchSemaphore = Semaphore(4)

    suspend fun syncBlend(
        playlistId: Long,
        onProgress: (String) -> Unit = {}
    ): Result<BlendSyncSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val room = Database.blendRoomOnce(playlistId)
                ?: error("This playlist is not linked to a Blend room.")

            onProgress("Fetching Blend room...")
            val remote = BlendApiClient.fetchRoom(
                serverUrl = room.serverUrl,
                code = room.roomCode,
                refresh = true
            ).getOrThrow()

            val buckets = ArrayList<ContributorBucket>()
            var unmatchedSpotify = 0
            val emptySubmissions = ArrayList<String>()

            // 1. Host's own local playlist is 1st by default (Favorites unless changed)
            val hostSongs: List<Song> = when (room.hostSourceType) {
                BlendRoom.HOST_SOURCE_FAVORITES -> Database.favoritesOnce()
                BlendRoom.HOST_SOURCE_PLAYLIST -> room.hostSourcePlaylistId
                    ?.let { Database.playlistSongsOnce(it) }
                    .orEmpty()
                else -> emptyList()
            }
            if (hostSongs.isNotEmpty()) {
                val hostLabel = when (room.hostSourceType) {
                    BlendRoom.HOST_SOURCE_FAVORITES -> "${remote.hostName} (Liked)"
                    BlendRoom.HOST_SOURCE_PLAYLIST -> {
                        val sourceName = room.hostSourcePlaylistId
                            ?.let { Database.playlistOnce(it)?.name }
                        if (sourceName != null) "${remote.hostName} ($sourceName)" else remote.hostName
                    }
                    else -> remote.hostName
                }
                buckets.add(
                    ContributorBucket(
                        contributorId = "host",
                        displayName = hostLabel,
                        tracks = hostSongs.map {
                            BlendCandidateTrack(
                                songId = it.id,
                                title = it.title,
                                artistsText = it.artistsText
                            )
                        },
                        personName = remote.hostName.trim().ifEmpty { "Host" }
                    )
                )
            }

            // 2. Group remote submissions by contributor (preserving order)
            val contributorOrder = LinkedHashMap<String, MutableList<BlendSubmissionDto>>()
            for (sub in remote.submissions) {
                val key = sub.contributorName.trim().lowercase()
                contributorOrder.getOrPut(key) { mutableListOf() }.add(sub)
            }

            val totalRemoteSubs = remote.submissions.size
            var processedSubs = 0

            for ((contributorKey, subs) in contributorOrder) {
                val contributorName = subs.first().contributorName
                val contributorTracks = ArrayList<BlendCandidateTrack>()

                for (sub in subs) {
                    processedSubs++
                    when (sub.source) {
                        "youtube" -> {
                            onProgress("Loading ${sub.title} ($processedSubs/$totalRemoteSubs)...")
                            val browseId = if (sub.playlistId.startsWith("VL")) {
                                sub.playlistId
                            } else {
                                "VL${sub.playlistId}"
                            }
                            val items = Innertube.playlistPage(BrowseBody(browseId = browseId))
                                ?.completed()
                                ?.getOrNull()
                                ?.songsPage
                                ?.items
                                .orEmpty()

                            if (items.isEmpty()) {
                                emptySubmissions.add(sub.title)
                            }

                            for (item in items) {
                                val mediaItem = item.asMediaItem
                                Database.insert(mediaItem)
                                contributorTracks.add(
                                    BlendCandidateTrack(
                                        songId = mediaItem.mediaId,
                                        title = mediaItem.mediaMetadata.title?.toString().orEmpty(),
                                        artistsText = mediaItem.mediaMetadata.artist?.toString()
                                    )
                                )
                            }
                        }

                        "spotify" -> {
                            val totalTracks = sub.tracks.size
                            val doneCounter = AtomicInteger(0)
                            onProgress("Matching ${sub.title} (0/$totalTracks)...")

                            val matched: List<BlendCandidateTrack?> = coroutineScope {
                                sub.tracks.map { track ->
                                    async(Dispatchers.IO) {
                                        val result = resolveSpotifyTrack(track)
                                        val done = doneCounter.incrementAndGet()
                                        if (done == totalTracks || done % 5 == 0) {
                                            onProgress("Matching ${sub.title} ($done/$totalTracks)...")
                                        }
                                        result
                                    }
                                }.awaitAll()
                            }

                            var matchedCount = 0
                            for (item in matched) {
                                if (item != null) {
                                    contributorTracks.add(item)
                                    matchedCount++
                                } else {
                                    unmatchedSpotify++
                                }
                            }
                            if (matchedCount == 0) {
                                emptySubmissions.add(sub.title)
                            }
                        }
                    }
                }

                if (contributorTracks.isNotEmpty()) {
                    buckets.add(
                        ContributorBucket(
                            contributorId = "friend:$contributorKey",
                            displayName = contributorName,
                            tracks = contributorTracks,
                            personName = contributorName.trim().ifEmpty { "Friend" }
                        )
                    )
                }
            }

            onProgress("Mixing blend...")
            val mix = BlendMixer.mix(buckets)
            val syncedAtMs = System.currentTimeMillis()

            // 3. Persist blended playlist & updated metadata atomically
            DatabaseInitializer.Instance.runInTransaction {
                Database.clearPlaylist(playlistId)
                val maps = mix.songIds.mapIndexed { index, songId ->
                    SongPlaylistMap(
                        songId = songId,
                        playlistId = playlistId,
                        position = index
                    )
                }
                Database.insertSongPlaylistMaps(maps)

                Database.playlistOnce(playlistId)?.let { existingPlaylist ->
                    if (existingPlaylist.name != remote.name && remote.name.isNotBlank()) {
                        Database.update(existingPlaylist.copy(name = remote.name))
                    }
                }

                val summaryText = mix.contributorNames.joinToString(", ").takeIf { it.isNotBlank() }
                Database.upsert(
                    room.copy(
                        lastSyncedAt = syncedAtMs,
                        contributorSummary = summaryText,
                        syncedPeopleCount = mix.peopleCount
                    )
                )
            }

            BlendPickerStore.save(playlistId, mix.songPickers)

            // Best-effort sync metadata report to server so the web companion shows latest sync & people count
            if (!room.hostSecret.isNullOrBlank()) {
                BlendApiClient.updateRoom(
                    serverUrl = room.serverUrl,
                    code = room.roomCode,
                    hostSecret = room.hostSecret,
                    lastSyncedAtMs = syncedAtMs,
                    syncedPeopleCount = mix.peopleCount
                )
            }

            BlendSyncSummary(
                totalSongs = mix.songIds.size,
                sharedSongs = mix.sharedSongCount,
                contributorCount = mix.peopleCount,
                unmatchedSpotifyTracks = unmatchedSpotify,
                emptySubmissions = emptySubmissions
            )
        }
    }

    private suspend fun resolveSpotifyTrack(track: BlendTrackDto): BlendCandidateTrack? {
        val cacheKey = track.uri?.takeIf { it.isNotBlank() }
            ?: "sp:${BlendMixer.normalize(track.title)}|${BlendMixer.normalize(track.artists)}"

        // Fast path: reuse previous YouTube Music match from local Room cache
        Database.trackMatch(cacheKey)?.let { cached ->
            Database.songOnce(cached.songId)?.let { song ->
                return BlendCandidateTrack(
                    songId = song.id,
                    title = song.title,
                    artistsText = song.artistsText
                )
            }
        }

        val query = buildString {
            append(track.title)
            if (track.artists.isNotBlank()) {
                append(' ')
                append(track.artists.split(",").take(2).joinToString(" "))
            }
        }.trim()

        val candidates = searchSemaphore.withPermit {
            Innertube.searchPage(
                body = SearchBody(
                    query = query,
                    params = Innertube.SearchFilter.Song.value
                ),
                fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
            )?.getOrNull()?.items.orEmpty()
        }

        val best = pickBestMatch(track, candidates) ?: return null
        val mediaItem = best.asMediaItem
        Database.insert(mediaItem)
        Database.upsert(
            TrackMatchCache(
                cacheKey = cacheKey,
                songId = mediaItem.mediaId,
                matchedAt = System.currentTimeMillis()
            )
        )

        return BlendCandidateTrack(
            songId = mediaItem.mediaId,
            title = mediaItem.mediaMetadata.title?.toString() ?: track.title,
            artistsText = mediaItem.mediaMetadata.artist?.toString() ?: track.artists
        )
    }

    internal fun pickBestMatch(
        target: BlendTrackDto,
        candidates: List<Innertube.SongItem>
    ): Innertube.SongItem? {
        if (candidates.isEmpty()) return null
        val targetTitle = BlendMixer.normalize(target.title)
        val targetArtists = target.artists
            .split(",", "&")
            .map(BlendMixer::normalize)
            .filter { it.isNotBlank() }

        return candidates.take(6).maxByOrNull { candidate ->
            var score = 0
            val candTitle = BlendMixer.normalize(candidate.info?.name.orEmpty())
            val candArtists = candidate.authors
                ?.joinToString(" ") { it.name.orEmpty() }
                ?.let(BlendMixer::normalize)
                .orEmpty()

            if (candTitle == targetTitle) {
                score += 50
            } else if (candTitle.contains(targetTitle) || targetTitle.contains(candTitle)) {
                score += 30
            }

            if (targetArtists.any { artist -> candArtists.contains(artist) }) {
                score += 35
            }

            // Prefer matching track duration when available (avoids slowed/remix/live clips)
            val targetDurationSec = target.durationMs?.div(1000L)
            val candDurationSec = parseDurationSeconds(candidate.durationText)
            if (targetDurationSec != null && candDurationSec != null) {
                val diff = abs(targetDurationSec - candDurationSec)
                score += when {
                    diff <= 3L -> 20
                    diff <= 10L -> 10
                    diff > 45L -> -20
                    else -> 0
                }
            }

            score
        }
    }

    private fun parseDurationSeconds(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> null
        }
    }
}
