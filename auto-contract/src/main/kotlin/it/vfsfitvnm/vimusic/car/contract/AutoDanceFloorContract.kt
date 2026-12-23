package it.vfsfitvnm.vimusic.car.contract

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicReference

enum class AutoDanceFloorMode(val displayName: String, val isPlayStoreCompliant: Boolean) {
    SURFACE_SIDELOAD(
        displayName = "Fullscreen Live Surface (Sideload)",
        isPlayStoreCompliant = false
    ),
    MEDIA_COMPLIANT(
        displayName = "Media-Only Artwork (Play Store Compliant)",
        isPlayStoreCompliant = true
    )
}

interface AutoDanceFloorCapabilities {
    val mode: AutoDanceFloorMode
    val isCarAppToggleable: Boolean
    fun isCarAppEnabled(context: Context): Boolean
    fun setCarAppEnabled(context: Context, enabled: Boolean)
}

data class AutoAvatarConfig(
    val headShape: String = "round",
    val skin: String = "peach",
    val ears: String = "none",
    val hairStyle: String = "wavy",
    val hairColor: String = "ink",
    val eyes: String = "classic",
    val mouth: String = "smile",
    val topStyle: String = "hoodie",
    val topColor: String = "terracotta",
    val sleeve: String = "long",
    val armPose: String = "relaxed",
    val pantsStyle: String = "joggers",
    val pantsColor: String = "charcoal",
    val shoeStyle: String = "sneakers",
    val shoeColor: String = "white",
    val danceStyle: String = "groove",
    val vibe: String = "gentle",
    val pedestal: String = "oat",
    val prop: String = "none"
)

data class AutoDancerInfo(
    val clientId: String,
    val displayName: String,
    val avatar: AutoAvatarConfig,
    val hasCustomAvatar: Boolean,
    val isHost: Boolean,
    val isOnline: Boolean,
    val currentVote: String? // "cheer" | "skip" | null
)

data class AutoDanceFloorState(
    val isLiveBlendActive: Boolean = false,
    val roomName: String = "ViMusic Dance Floor",
    val hostName: String = "Host",
    val trackTitle: String = "",
    val trackArtist: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val cheerCount: Int = 0,
    val skipCount: Int = 0,
    val skipThreshold: Int = 1,
    val onlineCount: Int = 1,
    val members: List<AutoDancerInfo> = emptyList(),
    val albumArt: Bitmap? = null,
    val hostAvatar: AutoAvatarConfig? = null
)

interface AutoTransportController {
    fun togglePlayPause()
    fun skipToNext()
    fun skipToPrevious()
}

/**
 * Decoupled reactive bridge between PlayerService and whichever Android Auto module
 * (`:car-dancefloor-surface` or `:car-dancefloor-compliant`) is compiled into the app.
 */
object AutoDanceFloorBridge {
    private val _state = MutableStateFlow(AutoDanceFloorState())
    val state: StateFlow<AutoDanceFloorState> = _state.asStateFlow()

    private val transportRef = AtomicReference<AutoTransportController?>(null)

    fun updateState(newState: AutoDanceFloorState) {
        _state.value = newState
    }

    fun registerTransportController(controller: AutoTransportController?) {
        transportRef.set(controller)
    }

    fun togglePlayPause() {
        transportRef.get()?.togglePlayPause()
    }

    fun skipToNext() {
        transportRef.get()?.skipToNext()
    }

    fun skipToPrevious() {
        transportRef.get()?.skipToPrevious()
    }
}
