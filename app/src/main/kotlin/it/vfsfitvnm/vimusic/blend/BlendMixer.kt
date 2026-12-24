package it.vfsfitvnm.vimusic.blend

import java.util.Locale
import kotlin.random.Random

data class BlendCandidateTrack(
    val songId: String,
    val title: String,
    val artistsText: String?
)

data class ContributorBucket(
    val contributorId: String,
    val displayName: String,
    val tracks: List<BlendCandidateTrack>,
    val personName: String = displayName
)

data class BlendMixResult(
    val songIds: List<String>,
    val sharedSongCount: Int,
    val contributorNames: List<String>,
    val songPickers: Map<String, List<String>> = emptyMap(),
    val peopleCount: Int = contributorNames.size
)

/**
 * Smart Blend mixer:
 * 1. Deduplicates songs by YouTube videoId AND normalized title+primary artist.
 * 2. Boosts songs that appear in 2+ distinct contributors' playlists to the top
 *    (ordered by overlap count descending).
 * 3. Fairly interleaves remaining unique songs round-robin across contributors,
 *    capping giant playlists at [maxUniquePerContributor] so one huge library
 *    doesn't drown out smaller playlists when shuffled.
 */
object BlendMixer {
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")
    private val PAREN_NOISE_REGEX =
        Regex("""\s*[\(\[](?:official|audio|video|lyric|lyrics|remaster(?:ed)?|hd|4k|explicit|clean|feat\.?|ft\.?)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE)

    fun canonicalKey(track: BlendCandidateTrack): String {
        val cleanTitle = normalize(PAREN_NOISE_REGEX.replace(track.title, ""))
        val primaryArtist = track.artistsText
            ?.split(",", "&", "feat.", "ft.", "•", " x ")
            ?.firstOrNull()
            ?.let(::normalize)
            .orEmpty()
        return if (cleanTitle.isNotEmpty() && primaryArtist.isNotEmpty()) {
            "$cleanTitle|$primaryArtist"
        } else {
            "id:${track.songId}"
        }
    }

    fun normalize(value: String): String =
        NON_ALNUM_REGEX.replace(value.lowercase(Locale.ROOT), " ").trim()

    fun mix(
        buckets: List<ContributorBucket>,
        maxUniquePerContributor: Int = 100,
        random: Random = Random.Default
    ): BlendMixResult {
        val activeBuckets = buckets.filter { it.tracks.isNotEmpty() }
        if (activeBuckets.isEmpty()) {
            return BlendMixResult(
                songIds = emptyList(),
                sharedSongCount = 0,
                contributorNames = emptyList()
            )
        }

        // Map each track to a unified dedupe key (preferring canonical title+artist,
        // and collapsing identical songIds even if metadata differs).
        val songIdToKey = HashMap<String, String>()
        val keyToRepresentativeId = LinkedHashMap<String, String>()
        val keyToContributors = LinkedHashMap<String, LinkedHashSet<String>>()
        val keyToPickerNames = LinkedHashMap<String, LinkedHashSet<String>>()
        val perContributorKeys = LinkedHashMap<String, LinkedHashSet<String>>()

        for (bucket in activeBuckets) {
            val bucketKeys = perContributorKeys.getOrPut(bucket.contributorId) { LinkedHashSet() }
            val pickerLabel = bucket.personName.trim().ifEmpty { bucket.displayName.trim() }
            for (track in bucket.tracks) {
                val key = songIdToKey[track.songId] ?: canonicalKey(track).also {
                    songIdToKey[track.songId] = it
                }
                keyToRepresentativeId.putIfAbsent(key, track.songId)
                keyToContributors.getOrPut(key) { LinkedHashSet() }.add(bucket.contributorId)
                if (pickerLabel.isNotEmpty()) {
                    keyToPickerNames.getOrPut(key) { LinkedHashSet() }.add(pickerLabel)
                }
                bucketKeys.add(key)
            }
        }

        // 1. Shared tracks (present in 2+ distinct contributors' playlists) go first!
        val sharedKeys = keyToContributors
            .filterValues { it.size >= 2 }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, LinkedHashSet<String>>> { it.value.size }
                    .thenBy { it.key }
            )
            .map { it.key }
        val sharedKeySet = sharedKeys.toHashSet()

        val result = ArrayList<String>(keyToRepresentativeId.size)
        val songPickers = LinkedHashMap<String, List<String>>(keyToRepresentativeId.size)
        for (key in sharedKeys) {
            keyToRepresentativeId[key]?.let { repId ->
                result.add(repId)
                songPickers[repId] = keyToPickerNames[key]?.toList().orEmpty()
            }
        }

        // 2. Remaining unique tracks per contributor, shuffled within each contributor
        //    and capped at maxUniquePerContributor so massive libraries stay balanced.
        val contributorQueues = activeBuckets.map { bucket ->
            val unique = perContributorKeys[bucket.contributorId]
                .orEmpty()
                .filterNot { it in sharedKeySet }
                .shuffled(random)
                .take(maxUniquePerContributor)
            ArrayDeque(unique)
        }

        // 3. Round-robin interleave across contributors (host is bucket 0 -> 1st turn!)
        val emitted = HashSet<String>(sharedKeySet)
        var progressed = true
        while (progressed) {
            progressed = false
            for (queue in contributorQueues) {
                while (queue.isNotEmpty()) {
                    val nextKey = queue.removeFirst()
                    if (emitted.add(nextKey)) {
                        keyToRepresentativeId[nextKey]?.let { repId ->
                            result.add(repId)
                            songPickers[repId] = keyToPickerNames[nextKey]?.toList().orEmpty()
                        }
                        progressed = true
                        break
                    }
                }
            }
        }

        val distinctPeopleCount = activeBuckets
            .map { bucket ->
                bucket.personName.trim().lowercase(Locale.ROOT).ifEmpty { bucket.contributorId }
            }
            .distinct()
            .size

        return BlendMixResult(
            songIds = result,
            sharedSongCount = sharedKeys.size,
            contributorNames = activeBuckets.map { it.displayName },
            songPickers = songPickers,
            peopleCount = distinctPeopleCount
        )
    }
}
