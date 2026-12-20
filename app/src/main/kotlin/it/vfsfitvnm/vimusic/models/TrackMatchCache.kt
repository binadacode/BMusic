package it.vfsfitvnm.vimusic.models

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

@Immutable
@Entity
data class TrackMatchCache(
    @PrimaryKey val cacheKey: String,
    val songId: String,
    val matchedAt: Long
)
