package it.vfsfitvnm.vimusic.blend

import it.vfsfitvnm.vimusic.car.contract.AnimatedDanceFloorRenderer
import it.vfsfitvnm.vimusic.car.contract.AutoAvatarConfig
import it.vfsfitvnm.vimusic.car.contract.AutoDancerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BlendHostAvatarTest {

    @Test
    fun serializeAndDeserializeRoundTripsAllCustomFields() {
        val original = AutoAvatarConfig(
            headShape = "square",
            skin = "caramel",
            ears = "hoops",
            hairStyle = "beanie",
            hairColor = "cobalt",
            eyes = "shades",
            mouth = "beard",
            topStyle = "jacket",
            topColor = "teal",
            sleeve = "rolled",
            armPose = "wave",
            pantsStyle = "cargo",
            pantsColor = "olive",
            shoeStyle = "hightops",
            shoeColor = "gold",
            danceStyle = "disco",
            vibe = "gentle",
            pedestal = "oat",
            prop = "none"
        )

        val serialized = BlendHostAvatarStore.serialize(original)
        val restored = BlendHostAvatarStore.deserialize(serialized)

        assertEquals(original, restored)
    }

    @Test
    fun deserializeRejectsEmptyAndSanitizesUnknownEnumValues() {
        assertNull(BlendHostAvatarStore.deserialize(null))
        assertNull(BlendHostAvatarStore.deserialize(""))
        assertNull(BlendHostAvatarStore.deserialize("{}"))

        val parsed = BlendHostAvatarStore.deserialize(
            """{"headShape":"invalidShape","hairStyle":"spiky","danceStyle":"robot","topColor":"nope"}"""
        )
        val defaults = AutoAvatarConfig()
        assertEquals(defaults.headShape, parsed?.headShape)
        assertEquals("spiky", parsed?.hairStyle)
        assertEquals("robot", parsed?.danceStyle)
        assertEquals(defaults.topColor, parsed?.topColor)
    }

    @Test
    fun resolveDancersUsesCustomHostAvatarOnSoloFloorAndLiveBlend() {
        val customHost = AutoAvatarConfig(
            headShape = "oval",
            skin = "warm",
            hairStyle = "cap",
            hairColor = "gold",
            topStyle = "striped",
            topColor = "cobalt",
            danceStyle = "headbang"
        )

        // Solo floor (no members yet) uses custom host avatar
        val soloDancers = AnimatedDanceFloorRenderer.resolveDancers(
            members = emptyList(),
            hostName = "Host",
            hostAvatar = customHost
        )
        assertEquals(1, soloDancers.size)
        assertEquals(customHost, soloDancers.first().avatar)

        // Live blend where server hasn't returned host custom avatar yet still renders custom host avatar
        val liveDancers = AnimatedDanceFloorRenderer.resolveDancers(
            members = listOf(
                AutoDancerInfo(
                    clientId = "host",
                    displayName = "Host",
                    avatar = AutoAvatarConfig(),
                    hasCustomAvatar = false,
                    isHost = true,
                    isOnline = true,
                    currentVote = null
                ),
                AutoDancerInfo(
                    clientId = "guest_1",
                    displayName = "Maya",
                    avatar = AutoAvatarConfig(),
                    hasCustomAvatar = false,
                    isHost = false,
                    isOnline = true,
                    currentVote = "cheer"
                )
            ),
            hostName = "Host",
            hostAvatar = customHost
        )
        val hostDancer = liveDancers.first { it.isHost }
        assertEquals(customHost, hostDancer.avatar)
        assertNotEquals(
            AnimatedDanceFloorRenderer.createDeterministicAvatar("Host", 0),
            hostDancer.avatar
        )
    }
}
