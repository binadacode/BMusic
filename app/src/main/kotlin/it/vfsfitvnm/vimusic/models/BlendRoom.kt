package it.vfsfitvnm.vimusic.models

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Immutable
@Entity(
    foreignKeys = [
        ForeignKey(
            entity = Playlist::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class BlendRoom(
    @PrimaryKey val playlistId: Long,
    val serverUrl: String,
    val roomCode: String,
    val hostSecret: String? = null,
    val hostSourceType: String = HOST_SOURCE_FAVORITES,
    val hostSourcePlaylistId: Long? = null,
    val lastSyncedAt: Long? = null,
    val contributorSummary: String? = null,
    val syncedPeopleCount: Int? = null
) {
    companion object {
        const val HOST_SOURCE_FAVORITES = "favorites"
        const val HOST_SOURCE_PLAYLIST = "playlist"
        const val HOST_SOURCE_NONE = "none"
    }

    val shareUrl: String
        get() = "${serverUrl.trimEnd('/')}/b/$roomCode"
}
