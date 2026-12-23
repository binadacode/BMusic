package it.vfsfitvnm.vimusic.blend

import it.vfsfitvnm.vimusic.car.contract.AnimatedDanceFloorRenderer
import it.vfsfitvnm.vimusic.car.contract.AutoAvatarConfig
import it.vfsfitvnm.vimusic.car.contract.AutoDancerInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class BlendDanceFloorAvatarStabilityTest {

    private fun dancer(
        id: String,
        name: String,
        isHost: Boolean = false,
        isOnline: Boolean = true,
        hasCustomAvatar: Boolean = false,
        avatar: AutoAvatarConfig = AutoAvatarConfig(),
        vote: String? = null
    ) = AutoDancerInfo(
        clientId = id,
        displayName = name,
        avatar = avatar,
        hasCustomAvatar = hasCustomAvatar,
        isHost = isHost,
        isOnline = isOnline,
        currentVote = vote
    )

    @Test
    fun hostAvatarDoesNotChangeWhenGuestsCheerOrSkip() {
        val hostName = "Host"
        val soloHostAvatar = AnimatedDanceFloorRenderer.resolveDancers(emptyList(), hostName)
            .first { it.isHost }
            .avatar

        val beforeVote = AnimatedDanceFloorRenderer.resolveDancers(
            members = listOf(
                dancer(id = "host", name = hostName, isHost = true),
                dancer(id = "g_1", name = "Maya", hasCustomAvatar = true)
            ),
            hostName = hostName
        )
        val afterCheer = AnimatedDanceFloorRenderer.resolveDancers(
            members = listOf(
                dancer(id = "host", name = hostName, isHost = true),
                dancer(id = "g_1", name = "Maya", hasCustomAvatar = true, vote = "cheer")
            ),
            hostName = hostName
        )
        val afterSkip = AnimatedDanceFloorRenderer.resolveDancers(
            members = listOf(
                dancer(id = "host", name = hostName, isHost = true),
                dancer(id = "g_1", name = "Maya", hasCustomAvatar = true, vote = "skip"),
                dancer(id = "g_2", name = "Alex", hasCustomAvatar = false, vote = "cheer")
            ),
            hostName = hostName
        )

        val hostBefore = beforeVote.first { it.isHost }.avatar
        val hostAfterCheer = afterCheer.first { it.isHost }.avatar
        val hostAfterSkip = afterSkip.first { it.isHost }.avatar

        assertEquals(soloHostAvatar, hostBefore)
        assertEquals(hostBefore, hostAfterCheer)
        assertEquals(hostBefore, hostAfterSkip)
    }

    @Test
    fun nonCustomGuestAvatarRemainsStableWhenAnotherGuestCheers() {
        val before = AnimatedDanceFloorRenderer.resolveDancers(
            members = listOf(
                dancer(id = "host", name = "Host", isHost = true),
                dancer(id = "g_1", name = "Alex", hasCustomAvatar = false),
                dancer(id = "g_2", name = "Sam", hasCustomAvatar = false)
            ),
            hostName = "Host"
        )
        val after = AnimatedDanceFloorRenderer.resolveDancers(
            members = listOf(
                dancer(id = "host", name = "Host", isHost = true),
                dancer(id = "g_1", name = "Alex", hasCustomAvatar = false),
                dancer(id = "g_2", name = "Sam", hasCustomAvatar = false, vote = "cheer")
            ),
            hostName = "Host"
        )

        assertEquals(
            before.first { it.id == "g_1" }.avatar,
            after.first { it.id == "g_1" }.avatar
        )
        assertEquals(
            before.first { it.id == "g_2" }.avatar,
            after.first { it.id == "g_2" }.avatar
        )
    }
}
