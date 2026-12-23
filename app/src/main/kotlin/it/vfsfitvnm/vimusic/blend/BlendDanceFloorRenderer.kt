package it.vfsfitvnm.vimusic.blend

import android.graphics.Bitmap
import it.vfsfitvnm.vimusic.car.contract.AnimatedDanceFloorRenderer
import it.vfsfitvnm.vimusic.car.contract.AutoAvatarConfig
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorState
import it.vfsfitvnm.vimusic.car.contract.AutoDancerInfo

/**
 * Adapter bridging `:app`'s Blend DTOs (`BlendLiveStatusDto`, `BlendMemberDto`, `BlendAvatarDto`)
 * to the shared `:auto-contract` renderer ([AnimatedDanceFloorRenderer]).
 */
object BlendDanceFloorRenderer {

    fun toAutoAvatar(avatar: BlendAvatarDto): AutoAvatarConfig = AutoAvatarConfig(
        headShape = avatar.headShape,
        skin = avatar.skin,
        ears = avatar.ears,
        hairStyle = avatar.hairStyle,
        hairColor = avatar.hairColor,
        eyes = avatar.eyes,
        mouth = avatar.mouth,
        topStyle = avatar.topStyle,
        topColor = avatar.topColor,
        sleeve = avatar.sleeve,
        armPose = avatar.armPose,
        pantsStyle = avatar.pantsStyle,
        pantsColor = avatar.pantsColor,
        shoeStyle = avatar.shoeStyle,
        shoeColor = avatar.shoeColor,
        danceStyle = avatar.danceStyle,
        vibe = avatar.vibe,
        pedestal = avatar.pedestal,
        prop = avatar.prop
    )

    fun toAutoDancer(member: BlendMemberDto): AutoDancerInfo = AutoDancerInfo(
        clientId = member.clientId,
        displayName = member.displayName,
        avatar = toAutoAvatar(member.avatar),
        hasCustomAvatar = member.hasCustomAvatar,
        isHost = member.isHost,
        isOnline = member.isOnline,
        currentVote = member.currentVote
    )

    fun effectiveSkipThreshold(status: BlendLiveStatusDto?): Int {
        val serverThreshold = (status?.skipThreshold ?: 1).coerceAtLeast(1)
        val guestCount = status?.members?.count { !it.isHost } ?: 0
        val floorThreshold = if (guestCount <= 1) 1 else (guestCount / 2) + 1
        return maxOf(serverThreshold, floorThreshold).coerceAtLeast(1)
    }

    fun toAutoState(
        isLiveBlendActive: Boolean,
        status: BlendLiveStatusDto?,
        fallbackRoomName: String,
        fallbackHostName: String,
        trackTitle: String,
        trackArtist: String,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        albumArt: Bitmap?,
        hostAvatar: AutoAvatarConfig? = null
    ): AutoDanceFloorState = AutoDanceFloorState(
        isLiveBlendActive = isLiveBlendActive,
        roomName = status?.roomName?.takeIf { it.isNotBlank() } ?: fallbackRoomName.ifBlank { "Live Blend" },
        hostName = status?.hostName?.takeIf { it.isNotBlank() } ?: fallbackHostName.ifBlank { "Host" },
        trackTitle = trackTitle,
        trackArtist = trackArtist,
        isPlaying = isPlaying,
        positionMs = positionMs,
        durationMs = durationMs,
        cheerCount = status?.cheerCount ?: 0,
        skipCount = status?.skipCount ?: 0,
        skipThreshold = effectiveSkipThreshold(status),
        onlineCount = status?.onlineCount ?: 1,
        members = status?.members?.map(::toAutoDancer).orEmpty(),
        albumArt = albumArt,
        hostAvatar = hostAvatar
    )

    fun buildRenderKey(
        status: BlendLiveStatusDto?,
        fallbackRoomName: String,
        fallbackHostName: String,
        trackTitle: String,
        hasAlbumArt: Boolean,
        hostAvatar: AutoAvatarConfig? = null,
        isLiveBlendActive: Boolean = (status != null),
        trackArtist: String = "",
        isPlaying: Boolean = false
    ): String {
        val state = toAutoState(
            isLiveBlendActive = isLiveBlendActive,
            status = status,
            fallbackRoomName = fallbackRoomName,
            fallbackHostName = fallbackHostName,
            trackTitle = trackTitle,
            trackArtist = trackArtist,
            isPlaying = isPlaying,
            positionMs = 0L,
            durationMs = 0L,
            albumArt = null,
            hostAvatar = hostAvatar
        )
        return "${AnimatedDanceFloorRenderer.buildRenderKey(state, hasAlbumArt = hasAlbumArt)}#$trackArtist#$isPlaying"
    }

    fun render(
        status: BlendLiveStatusDto?,
        fallbackRoomName: String,
        fallbackHostName: String,
        trackTitle: String,
        albumArt: Bitmap? = null,
        sizePx: Int = 640,
        hostAvatar: AutoAvatarConfig? = null,
        isLiveBlendActive: Boolean = true,
        trackArtist: String = "",
        isPlaying: Boolean = false,
        timeSec: Float = 0f
    ): Bitmap {
        val state = toAutoState(
            isLiveBlendActive = isLiveBlendActive,
            status = status,
            fallbackRoomName = fallbackRoomName,
            fallbackHostName = fallbackHostName,
            trackTitle = trackTitle,
            trackArtist = trackArtist,
            isPlaying = isPlaying,
            positionMs = 0L,
            durationMs = 0L,
            albumArt = albumArt,
            hostAvatar = hostAvatar
        )
        return AnimatedDanceFloorRenderer.renderSquareCard(
            state = state,
            sizePx = sizePx,
            timeSec = timeSec
        )
    }
}
