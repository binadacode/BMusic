package it.vfsfitvnm.vimusic.blend

import org.junit.Assert.assertEquals
import org.junit.Test

class BlendSkipThresholdTest {

    private fun member(id: String, name: String, isHost: Boolean = false, isOnline: Boolean = true) =
        BlendMemberDto(
            clientId = id,
            displayName = name,
            avatar = BlendAvatarDto(),
            hasCustomAvatar = false,
            isHost = isHost,
            isOnline = isOnline,
            currentVote = null
        )

    @Test
    fun threePeopleOnFloorRequireTwoSkipVotesEvenIfServerReturnedOne() {
        val status = BlendLiveStatusDto(
            shouldSkipTrackId = null,
            cheerCount = 0,
            skipCount = 0,
            skipThreshold = 1,
            onlineCount = 2,
            submissionCount = 2,
            roomName = "test",
            hostName = "Host",
            members = listOf(
                member("host", "Host", isHost = true, isOnline = true),
                member("g_1", "You", isHost = false, isOnline = true),
                member("g_2", "Test", isHost = false, isOnline = false)
            )
        )

        assertEquals(2, BlendDanceFloorRenderer.effectiveSkipThreshold(status))
    }

    @Test
    fun twoPeopleHostPlusOneGuestRequiresOneSkipVote() {
        val status = BlendLiveStatusDto(
            shouldSkipTrackId = null,
            cheerCount = 0,
            skipCount = 0,
            skipThreshold = 1,
            onlineCount = 2,
            submissionCount = 1,
            members = listOf(
                member("host", "Host", isHost = true),
                member("g_1", "You", isHost = false)
            )
        )

        assertEquals(1, BlendDanceFloorRenderer.effectiveSkipThreshold(status))
    }

    @Test
    fun fivePeopleHostPlusFourGuestsRequiresThreeSkipVotes() {
        val status = BlendLiveStatusDto(
            shouldSkipTrackId = null,
            cheerCount = 0,
            skipCount = 0,
            skipThreshold = 1,
            onlineCount = 5,
            submissionCount = 4,
            members = listOf(
                member("host", "Host", isHost = true),
                member("g_1", "A"),
                member("g_2", "B"),
                member("g_3", "C"),
                member("g_4", "D")
            )
        )

        assertEquals(3, BlendDanceFloorRenderer.effectiveSkipThreshold(status))
    }
}
