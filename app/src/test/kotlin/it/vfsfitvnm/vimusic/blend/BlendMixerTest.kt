package it.vfsfitvnm.vimusic.blend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BlendMixerTest {

    @Test
    fun sharedSongsAreBoostedToTopAndDeduplicated() {
        val host = ContributorBucket(
            contributorId = "host",
            displayName = "You (Liked)",
            personName = "Alex",
            tracks = listOf(
                BlendCandidateTrack("yt1", "Blinding Lights", "The Weeknd"),
                BlendCandidateTrack("yt2", "Host Song A", "Artist A"),
                BlendCandidateTrack("yt3", "Host Song B", "Artist B")
            )
        )
        val maya = ContributorBucket(
            contributorId = "friend:maya",
            displayName = "Maya",
            tracks = listOf(
                // Different videoId, same normalized title + artist -> still detected as shared!
                BlendCandidateTrack("yt1_alt", "Blinding Lights (Official Audio)", "The Weeknd"),
                BlendCandidateTrack("yt4", "Maya Song A", "Artist C"),
                BlendCandidateTrack("yt5", "Maya Song B", "Artist D")
            )
        )
        val liam = ContributorBucket(
            contributorId = "friend:liam",
            displayName = "Liam",
            tracks = listOf(
                BlendCandidateTrack("yt1", "Blinding Lights", "The Weeknd"),
                BlendCandidateTrack("yt4", "Maya Song A", "Artist C"),
                BlendCandidateTrack("yt6", "Liam Song A", "Artist E")
            )
        )

        val result = BlendMixer.mix(listOf(host, maya, liam), random = Random(42))

        assertEquals(2, result.sharedSongCount)
        // Song shared by all 3 people must be #1; song shared by 2 people must be #2
        assertEquals("yt1", result.songIds[0])
        assertEquals("yt4", result.songIds[1])
        // Deduplicated total: yt1, yt4, yt2, yt3, yt5, yt6 = 6 unique tracks
        assertEquals(6, result.songIds.size)
        assertEquals(6, result.songIds.distinct().size)
        // Per-song pickers preserve all owners (multi-owner for shared tracks, single for unique)
        assertEquals(listOf("Alex", "Maya", "Liam"), result.songPickers["yt1"])
        assertEquals(listOf("Maya", "Liam"), result.songPickers["yt4"])
        assertEquals(listOf("Alex"), result.songPickers["yt2"])
        assertEquals(listOf("Liam"), result.songPickers["yt6"])
    }

    @Test
    fun roundRobinInterleavesFairlyAndCapsGiantLibraries() {
        val giantHost = ContributorBucket(
            contributorId = "host",
            displayName = "You (Liked)",
            tracks = (1..250).map { i ->
                BlendCandidateTrack("h$i", "Host Track $i", "Host Artist $i")
            }
        )
        val smallFriend = ContributorBucket(
            contributorId = "friend:sam",
            displayName = "Sam",
            tracks = (1..10).map { i ->
                BlendCandidateTrack("s$i", "Sam Track $i", "Sam Artist $i")
            }
        )

        val result = BlendMixer.mix(
            buckets = listOf(giantHost, smallFriend),
            maxUniquePerContributor = 50,
            random = Random(7)
        )

        // 50 capped from host + 10 from friend = 60
        assertEquals(60, result.songIds.size)
        // First 20 tracks must strictly alternate host, friend, host, friend...
        for (i in 0 until 20 step 2) {
            assertTrue("Expected host track at index $i", result.songIds[i].startsWith("h"))
            assertTrue("Expected friend track at index ${i + 1}", result.songIds[i + 1].startsWith("s"))
        }
    }

    @Test
    fun parseBlendInputHandlesFullUrlsAndCodes() {
        val fromUrl = BlendApiClient.parseBlendInput(
            "https://vimusic-blend.vercel.app/b/AbC12345",
            defaultServerUrl = ""
        )
        assertNotNull(fromUrl)
        assertEquals("https://vimusic-blend.vercel.app", fromUrl!!.first)
        assertEquals("abc12345", fromUrl.second)

        val fromCode = BlendApiClient.parseBlendInput(
            "k9x4m2p8",
            defaultServerUrl = "https://vimusic-blend.vercel.app/"
        )
        assertNotNull(fromCode)
        assertEquals("https://vimusic-blend.vercel.app", fromCode!!.first)
        assertEquals("k9x4m2p8", fromCode.second)

        val invalid = BlendApiClient.parseBlendInput("not a valid link!", "")
        assertNull(invalid)
    }

    @Test
    fun peopleCountDeduplicatesSamePersonAcrossBuckets() {
        val host = ContributorBucket(
            contributorId = "host",
            displayName = "Host (Liked)",
            personName = "Host",
            tracks = listOf(BlendCandidateTrack("s1", "Song 1", "Artist 1"))
        )
        val duplicateHostSub = ContributorBucket(
            contributorId = "friend:host",
            displayName = "Host",
            personName = "Host",
            tracks = listOf(BlendCandidateTrack("s2", "Song 2", "Artist 2"))
        )
        val friend = ContributorBucket(
            contributorId = "friend:aloha",
            displayName = "Aloha",
            personName = "Aloha",
            tracks = listOf(BlendCandidateTrack("s3", "Song 3", "Artist 3"))
        )

        val result = BlendMixer.mix(listOf(host, duplicateHostSub, friend), random = Random(1))
        assertEquals(2, result.peopleCount)
    }
}
