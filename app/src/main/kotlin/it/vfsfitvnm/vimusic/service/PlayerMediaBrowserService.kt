package it.vfsfitvnm.vimusic.service

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.ApplicationInfo
import android.media.MediaDescription as BrowserMediaDescription
import android.media.browse.MediaBrowser.MediaItem as BrowserMediaItem
import android.media.session.MediaSession
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import android.service.media.MediaBrowserService
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.cache.Cache
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.NavigationEndpoint
import it.vfsfitvnm.innertube.models.bodies.BrowseBody
import it.vfsfitvnm.innertube.models.bodies.NextBody
import it.vfsfitvnm.innertube.requests.albumPage
import it.vfsfitvnm.innertube.requests.artistPage
import it.vfsfitvnm.innertube.requests.playlistPage
import it.vfsfitvnm.innertube.requests.relatedPage
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.R
import it.vfsfitvnm.vimusic.enums.AlbumSortBy
import it.vfsfitvnm.vimusic.enums.ArtistSortBy
import it.vfsfitvnm.vimusic.enums.PlaylistSortBy
import it.vfsfitvnm.vimusic.enums.SongSortBy
import it.vfsfitvnm.vimusic.enums.SortOrder
import it.vfsfitvnm.vimusic.models.Album
import it.vfsfitvnm.vimusic.models.Artist
import it.vfsfitvnm.vimusic.models.PlaylistPreview
import it.vfsfitvnm.vimusic.models.Song
import it.vfsfitvnm.vimusic.models.SongWithContentLength
import it.vfsfitvnm.vimusic.utils.albumSortByKey
import it.vfsfitvnm.vimusic.utils.albumSortOrderKey
import it.vfsfitvnm.vimusic.utils.artistSortByKey
import it.vfsfitvnm.vimusic.utils.artistSortOrderKey
import it.vfsfitvnm.vimusic.utils.asMediaItem
import it.vfsfitvnm.vimusic.utils.forcePlay
import it.vfsfitvnm.vimusic.utils.forcePlayAtIndex
import it.vfsfitvnm.vimusic.utils.forceSeekToNext
import it.vfsfitvnm.vimusic.utils.forceSeekToPrevious
import it.vfsfitvnm.vimusic.utils.getEnum
import it.vfsfitvnm.vimusic.utils.intent
import it.vfsfitvnm.vimusic.utils.playlistSortByKey
import it.vfsfitvnm.vimusic.utils.playlistSortOrderKey
import it.vfsfitvnm.vimusic.utils.preferences
import it.vfsfitvnm.vimusic.utils.songSortByKey
import it.vfsfitvnm.vimusic.utils.songSortOrderKey
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class PlayerMediaBrowserService : MediaBrowserService(), ServiceConnection {
    private val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastSongs = emptyList<Song>()

    @Volatile
    private var cachedQuickPicksKey: String? = null

    @Volatile
    private var cachedQuickPicksAtMs: Long = 0L

    @Volatile
    private var cachedQuickPicksPage: Innertube.RelatedPage? = null

    private val quickPickMediaItems = ConcurrentHashMap<String, MediaItem>()
    private val cachedCollectionItems = ConcurrentHashMap<String, List<MediaItem>>()

    private var bound = false
    private var isBindingRequested = false
    private var isCarClientConnected = false
    private var playerBinder: PlayerService.Binder? = null

    override fun onCreate() {
        super.onCreate()
        ensurePlayerServiceBound()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isCarClientConnected = false
        playerBinder?.setCarMediaClientConnected(false)
        playerBinder?.setMediaBrowserConnected(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isCarClientConnected = false
        playerBinder?.setCarMediaClientConnected(false)
        playerBinder?.setMediaBrowserConnected(false)
        if (bound || isBindingRequested) {
            runCatching { unbindService(this) }
        }
        bound = false
        isBindingRequested = false
        playerBinder = null
        coroutineScope.cancel()
        super.onDestroy()
    }

    private fun ensurePlayerServiceBound() {
        if (bound || isBindingRequested) return
        isBindingRequested = runCatching {
            bindService(intent<PlayerService>(), this, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
    }

    override fun onServiceConnected(className: ComponentName, service: IBinder) {
        if (service is PlayerService.Binder) {
            bound = true
            isBindingRequested = false
            playerBinder = service
            if (sessionToken == null) {
                sessionToken = service.mediaSession.sessionToken
            }
            service.mediaSession.setCallback(SessionCallback(service))
            service.setMediaBrowserConnected(true)
            if (isCarClientConnected) {
                service.setCarMediaClientConnected(true)
            }
        }
    }

    override fun onServiceDisconnected(name: ComponentName) {
        isCarClientConnected = false
        playerBinder?.setCarMediaClientConnected(false)
        playerBinder?.setMediaBrowserConnected(false)
        playerBinder = null
        bound = false
        isBindingRequested = false
    }

    private fun isClientAllowed(clientPackageName: String, clientUid: Int): Boolean {
        if (clientUid == Process.myUid() || clientUid == Process.SYSTEM_UID) {
            return true
        }
        if (clientPackageName in ALLOWED_CLIENT_PACKAGES) {
            return true
        }
        return runCatching {
            val appInfo = packageManager.getApplicationInfo(clientPackageName, 0)
            (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
        }.getOrDefault(false)
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): BrowserRoot? {
        if (!isClientAllowed(clientPackageName, clientUid)) {
            return null
        }

        if (clientPackageName in CAR_CLIENT_PACKAGES) {
            isCarClientConnected = true
            playerBinder?.setCarMediaClientConnected(true)
        }

        ensurePlayerServiceBound()

        val isRecent = rootHints?.getBoolean(EXTRA_RECENT, false) == true
        val isSuggested = rootHints?.getBoolean(EXTRA_SUGGESTED, false) == true
        val rootId = when {
            isRecent -> MediaId.recent
            isSuggested -> MediaId.suggested
            else -> MediaId.root
        }

        val extras = bundleOf(
            CONTENT_STYLE_SUPPORTED to true,
            CONTENT_STYLE_BROWSABLE_HINT to CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
            CONTENT_STYLE_PLAYABLE_HINT to CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
            SEARCH_SUPPORTED to true,
            EXTRA_RESERVE_SLOT_SKIP_TO_PREV to true,
            EXTRA_RESERVE_SLOT_SKIP_TO_NEXT to true,
            EXTRA_CAR_RESERVE_SLOT_SKIP_TO_PREV to true,
            EXTRA_CAR_RESERVE_SLOT_SKIP_TO_NEXT to true
        )

        return BrowserRoot(rootId, extras)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<BrowserMediaItem>>) {
        result.detach()
        coroutineScope.launch {
            val items = runCatching {
                when {
                    parentId == MediaId.recent -> loadRecentMediaItems()

                    parentId == MediaId.suggested -> loadSuggestedMediaItems()

                    parentId == MediaId.root -> mutableListOf(
                        quickPicksBrowserMediaItem,
                        songsBrowserMediaItem,
                        playlistsBrowserMediaItem,
                        artistsBrowserMediaItem,
                        albumsBrowserMediaItem
                    )

                    parentId == MediaId.quickPicks -> loadQuickPicksItems()

                    parentId == MediaId.songs -> loadLibrarySongsItems()

                    parentId == MediaId.playlists -> loadPlaylistsTabItems()

                    parentId == MediaId.blends -> Database
                        .blendPlaylistPreviews()
                        .first()
                        .map { it.asBrowsablePlaylistItem(isBlend = true) }
                        .toMutableList()

                    parentId == MediaId.artists -> loadArtistsTabItems()

                    parentId == MediaId.albums -> loadAlbumsTabItems()

                    parentId == MediaId.favoritesBrowse -> loadFavoritesBrowseItems()

                    parentId == MediaId.offlineBrowse -> loadOfflineBrowseItems()

                    parentId.startsWith("${MediaId.playlistBrowse}/") -> {
                        val playlistId = parentId.substringAfter('/').toLongOrNull()
                        if (playlistId != null) {
                            loadLocalPlaylistBrowseItems(playlistId, isBlend = false)
                        } else {
                            mutableListOf()
                        }
                    }

                    parentId.startsWith("${MediaId.blendBrowse}/") -> {
                        val playlistId = parentId.substringAfter('/').toLongOrNull()
                        if (playlistId != null) {
                            loadLocalPlaylistBrowseItems(playlistId, isBlend = true)
                        } else {
                            mutableListOf()
                        }
                    }

                    parentId.startsWith("${MediaId.artistBrowse}/") -> {
                        val artistId = parentId.substringAfter('/')
                        loadArtistBrowseItems(artistId, isRemote = false)
                    }

                    parentId.startsWith("${MediaId.remoteArtistBrowse}/") -> {
                        val artistId = parentId.substringAfter('/')
                        loadArtistBrowseItems(artistId, isRemote = true)
                    }

                    parentId.startsWith("${MediaId.albumBrowse}/") -> {
                        val albumId = parentId.substringAfter('/')
                        loadAlbumBrowseItems(albumId, isRemote = false)
                    }

                    parentId.startsWith("${MediaId.remoteAlbumBrowse}/") -> {
                        val albumId = parentId.substringAfter('/')
                        loadAlbumBrowseItems(albumId, isRemote = true)
                    }

                    parentId.startsWith("${MediaId.remotePlaylistBrowse}/") -> {
                        val browseId = parentId.substringAfter('/')
                        loadRemotePlaylistBrowseItems(browseId)
                    }

                    else -> mutableListOf()
                }
            }.getOrElse { mutableListOf() }

            result.sendResult(items)
        }
    }

    private suspend fun loadQuickPicksItems(): MutableList<BrowserMediaItem> {
        val items = mutableListOf<BrowserMediaItem>()
        val trending = Database.trending().first()
        val seedVideoId = trending?.id ?: DEFAULT_QUICK_PICKS_SEED_ID
        val related = getOrFetchQuickPicks(seedVideoId)

        if (trending != null) {
            quickPickMediaItems[trending.id] = trending.asMediaItem
            items += BrowserMediaItem(
                BrowserMediaDescription.Builder()
                    .setMediaId(MediaId.forQuickPickSong(trending.id))
                    .setTitle(trending.title)
                    .setSubtitle(trending.artistsText)
                    .setIconUri(trending.thumbnailUrl.toAutoArtworkUri())
                    .setExtras(groupExtras("Quick picks"))
                    .build(),
                BrowserMediaItem.FLAG_PLAYABLE
            )
        }

        val relatedSongs = related?.songs.orEmpty()
            .filter { it.key != trending?.id }
            .take(if (trending != null) 15 else 16)

        if (relatedSongs.isNotEmpty()) {
            relatedSongs.forEach { song ->
                val mediaItem = song.asMediaItem
                quickPickMediaItems[song.key] = mediaItem
                items += BrowserMediaItem(
                    BrowserMediaDescription.Builder()
                        .setMediaId(MediaId.forQuickPickSong(song.key))
                        .setTitle(song.info?.name ?: "Unknown")
                        .setSubtitle(song.authors?.joinToString("") { it.name ?: "" })
                        .setIconUri(song.thumbnail?.url.toAutoArtworkUri())
                        .setExtras(groupExtras("Quick picks"))
                        .build(),
                    BrowserMediaItem.FLAG_PLAYABLE
                )
            }
        } else {
            // Offline or slow-network fallback to local listening history.
            val localSongs = Database.songsByPlayTimeDesc().first()
                .filter { it.id != trending?.id }
                .take(16)
            localSongs.forEach { song ->
                quickPickMediaItems[song.id] = song.asMediaItem
                items += BrowserMediaItem(
                    BrowserMediaDescription.Builder()
                        .setMediaId(MediaId.forQuickPickSong(song.id))
                        .setTitle(song.title)
                        .setSubtitle(song.artistsText)
                        .setIconUri(song.thumbnailUrl.toAutoArtworkUri())
                        .setExtras(groupExtras("Quick picks"))
                        .build(),
                    BrowserMediaItem.FLAG_PLAYABLE
                )
            }
        }

        related?.albums.orEmpty().take(10).forEach { album ->
            items += BrowserMediaItem(
                BrowserMediaDescription.Builder()
                    .setMediaId(MediaId.forRemoteAlbumBrowse(album.key))
                    .setTitle(album.info?.name ?: "Album")
                    .setSubtitle(
                        album.authors?.joinToString("") { it.name ?: "" }
                            ?.takeIf { it.isNotBlank() }
                            ?: album.year
                    )
                    .setIconUri(album.thumbnail?.url.toAutoArtworkUri())
                    .setExtras(groupExtras("Related albums", childPlayableStyle = CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
                    .build(),
                BrowserMediaItem.FLAG_BROWSABLE
            )
        }

        related?.artists.orEmpty().take(10).forEach { artist ->
            items += BrowserMediaItem(
                BrowserMediaDescription.Builder()
                    .setMediaId(MediaId.forRemoteArtistBrowse(artist.key))
                    .setTitle(artist.info?.name ?: "Artist")
                    .setSubtitle(artist.subscribersCountText)
                    .setIconUri(artist.thumbnail?.url.toAutoArtworkUri())
                    .setExtras(groupExtras("Similar artists", childPlayableStyle = CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
                    .build(),
                BrowserMediaItem.FLAG_BROWSABLE
            )
        }

        related?.playlists.orEmpty().take(10).forEach { playlist ->
            val subtitle = listOfNotNull(
                playlist.channel?.name?.takeIf { it.isNotBlank() },
                playlist.songCount?.let { "$it songs" }
            ).joinToString(" · ").takeIf { it.isNotBlank() }
            items += BrowserMediaItem(
                BrowserMediaDescription.Builder()
                    .setMediaId(MediaId.forRemotePlaylistBrowse(playlist.key))
                    .setTitle(playlist.info?.name ?: "Playlist")
                    .setSubtitle(subtitle)
                    .setIconUri(playlist.thumbnail?.url.toAutoArtworkUri())
                    .setExtras(groupExtras("Playlists you might like", childPlayableStyle = CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
                    .build(),
                BrowserMediaItem.FLAG_BROWSABLE
            )
        }

        return items
    }

    private suspend fun getOrFetchQuickPicks(seedVideoId: String): Innertube.RelatedPage? {
        val now = SystemClock.elapsedRealtime()
        val cached = cachedQuickPicksPage
        if (cached != null &&
            cachedQuickPicksKey == seedVideoId &&
            now - cachedQuickPicksAtMs < QUICK_PICKS_CACHE_TTL_MS
        ) {
            return cached
        }

        val fetched = withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
            val primary = Innertube.relatedPage(NextBody(videoId = seedVideoId))?.getOrNull()
            if (primary != null || seedVideoId == DEFAULT_QUICK_PICKS_SEED_ID) {
                primary
            } else {
                Innertube.relatedPage(NextBody(videoId = DEFAULT_QUICK_PICKS_SEED_ID))?.getOrNull()
            }
        }

        if (fetched != null) {
            cachedQuickPicksKey = seedVideoId
            cachedQuickPicksAtMs = now
            cachedQuickPicksPage = fetched
        }
        return fetched ?: cached
    }

    private suspend fun loadLibrarySongsItems(): MutableList<BrowserMediaItem> {
        val sortBy = preferences.getEnum(songSortByKey, SongSortBy.DateAdded)
        val sortOrder = preferences.getEnum(songSortOrderKey, SortOrder.Descending)
        val songs = Database.songs(sortBy, sortOrder).first().take(MAX_LIBRARY_SONGS)
        lastSongs = songs
        return songs.map { it.asBrowserMediaItem }.toMutableList().apply {
            if (isNotEmpty()) {
                add(0, shuffleBrowserMediaItem(MediaId.shuffle))
            }
        }
    }

    private suspend fun loadPlaylistsTabItems(): MutableList<BrowserMediaItem> {
        val items = mutableListOf<BrowserMediaItem>()

        items += BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.favoritesBrowse)
                .setTitle("Favorites")
                .setIconUri(uriFor(R.drawable.heart))
                .setExtras(listChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

        items += BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.offlineBrowse)
                .setTitle("Offline")
                .setIconUri(uriFor(R.drawable.airplane))
                .setExtras(listChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

        val blendPreviews = Database.blendPlaylistPreviews().first()
        val blendIds = blendPreviews.map { it.playlist.id }.toSet()
        blendPreviews.forEach { preview ->
            val cover = Database.playlistThumbnailUrls(preview.playlist.id).first().firstOrNull()
            items += preview.asBrowsablePlaylistItem(
                isBlend = true,
                coverUrl = cover
            )
        }

        val sortBy = preferences.getEnum(playlistSortByKey, PlaylistSortBy.DateAdded)
        val sortOrder = preferences.getEnum(playlistSortOrderKey, SortOrder.Descending)
        val allPlaylists = Database.playlistPreviews(sortBy, sortOrder).first()
            .filterNot { it.playlist.id in blendIds }

        allPlaylists.forEach { preview ->
            val cover = Database.playlistThumbnailUrls(preview.playlist.id).first().firstOrNull()
            items += preview.asBrowsablePlaylistItem(
                isBlend = false,
                coverUrl = cover
            )
        }

        return items
    }

    private suspend fun loadArtistsTabItems(): MutableList<BrowserMediaItem> {
        val sortBy = preferences.getEnum(artistSortByKey, ArtistSortBy.DateAdded)
        val sortOrder = preferences.getEnum(artistSortOrderKey, SortOrder.Descending)
        return Database.artists(sortBy, sortOrder)
            .first()
            .map { it.asBrowsableMediaItem }
            .toMutableList()
    }

    private suspend fun loadAlbumsTabItems(): MutableList<BrowserMediaItem> {
        val sortBy = preferences.getEnum(albumSortByKey, AlbumSortBy.DateAdded)
        val sortOrder = preferences.getEnum(albumSortOrderKey, SortOrder.Descending)
        return Database.albums(sortBy, sortOrder)
            .first()
            .map { it.asBrowsableMediaItem }
            .toMutableList()
    }

    private suspend fun loadFavoritesBrowseItems(): MutableList<BrowserMediaItem> {
        val songs = Database.favorites().first()
        val mediaItems = songs.map(Song::asMediaItem)
        val collectionKey = MediaId.favoritesBrowse
        cachedCollectionItems[collectionKey] = mediaItems
        return buildCollectionTrackBrowserItems(
            collectionKey = collectionKey,
            items = mediaItems,
            includePlayAll = true
        )
    }

    private suspend fun loadOfflineBrowseItems(): MutableList<BrowserMediaItem> {
        val cache = playerBinder?.cache
        val songs = Database.songsWithContentLength().first()
            .filter { song ->
                if (cache == null) {
                    true
                } else {
                    song.contentLength?.let { cache.isCached(song.song.id, 0, it) } ?: false
                }
            }
            .map(SongWithContentLength::song)
        val mediaItems = songs.map(Song::asMediaItem)
        val collectionKey = MediaId.offlineBrowse
        cachedCollectionItems[collectionKey] = mediaItems
        return buildCollectionTrackBrowserItems(
            collectionKey = collectionKey,
            items = mediaItems,
            includePlayAll = true
        )
    }

    private suspend fun loadLocalPlaylistBrowseItems(
        playlistId: Long,
        isBlend: Boolean
    ): MutableList<BrowserMediaItem> {
        val songs = Database.playlistSongsOnce(playlistId)
        val mediaItems = songs.map(Song::asMediaItem)
        val collectionKey = if (isBlend) {
            MediaId.forBlendBrowse(playlistId)
        } else {
            MediaId.forPlaylistBrowse(playlistId)
        }
        cachedCollectionItems[collectionKey] = mediaItems
        return buildCollectionTrackBrowserItems(
            collectionKey = collectionKey,
            items = mediaItems,
            includePlayAll = true
        )
    }

    private suspend fun loadArtistBrowseItems(
        artistId: String,
        isRemote: Boolean
    ): MutableList<BrowserMediaItem> {
        val collectionKey = if (isRemote) {
            MediaId.forRemoteArtistBrowse(artistId)
        } else {
            MediaId.forArtistBrowse(artistId)
        }

        val localSongs = if (isRemote) emptyList() else Database.artistSongs(artistId).first()
        val mediaItems = if (localSongs.isNotEmpty()) {
            localSongs.map(Song::asMediaItem)
        } else {
            val remoteSongs = withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
                Innertube.artistPage(BrowseBody(browseId = artistId))?.getOrNull()?.songs
            }.orEmpty()
            remoteSongs.map { it.asMediaItem }
        }

        cachedCollectionItems[collectionKey] = mediaItems
        return buildCollectionTrackBrowserItems(
            collectionKey = collectionKey,
            items = mediaItems,
            includePlayAll = true
        )
    }

    private suspend fun loadAlbumBrowseItems(
        albumId: String,
        isRemote: Boolean
    ): MutableList<BrowserMediaItem> {
        val collectionKey = if (isRemote) {
            MediaId.forRemoteAlbumBrowse(albumId)
        } else {
            MediaId.forAlbumBrowse(albumId)
        }

        val localSongs = if (isRemote) emptyList() else Database.albumSongs(albumId).first()
        val mediaItems = if (localSongs.isNotEmpty()) {
            localSongs.map(Song::asMediaItem)
        } else {
            val remoteSongs = withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
                Innertube.albumPage(BrowseBody(browseId = albumId))?.getOrNull()?.songsPage?.items
            }.orEmpty()
            remoteSongs.map { it.asMediaItem }
        }

        cachedCollectionItems[collectionKey] = mediaItems
        return buildCollectionTrackBrowserItems(
            collectionKey = collectionKey,
            items = mediaItems,
            includePlayAll = true
        )
    }

    private suspend fun loadRemotePlaylistBrowseItems(browseId: String): MutableList<BrowserMediaItem> {
        val collectionKey = MediaId.forRemotePlaylistBrowse(browseId)
        val normalizedBrowseId = if (browseId.startsWith("VL")) browseId else "VL$browseId"
        val remoteSongs = withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
            Innertube.playlistPage(BrowseBody(browseId = normalizedBrowseId))
                ?.getOrNull()
                ?.songsPage
                ?.items
        }.orEmpty()

        val mediaItems = remoteSongs.map { it.asMediaItem }
        cachedCollectionItems[collectionKey] = mediaItems
        return buildCollectionTrackBrowserItems(
            collectionKey = collectionKey,
            items = mediaItems,
            includePlayAll = true
        )
    }

    private fun buildCollectionTrackBrowserItems(
        collectionKey: String,
        items: List<MediaItem>,
        includePlayAll: Boolean
    ): MutableList<BrowserMediaItem> {
        val result = mutableListOf<BrowserMediaItem>()
        if (items.isEmpty()) return result

        if (includePlayAll) {
            result += BrowserMediaItem(
                BrowserMediaDescription.Builder()
                    .setMediaId(MediaId.forCollectionAction(collectionKey, "play"))
                    .setTitle("Play all")
                    .setSubtitle("${items.size} songs")
                    .setIconUri(uriFor(R.drawable.play))
                    .build(),
                BrowserMediaItem.FLAG_PLAYABLE
            )
        }

        result += shuffleBrowserMediaItem(MediaId.forCollectionAction(collectionKey, "shuffle"))

        items.take(MAX_COLLECTION_SONGS).forEachIndexed { index, mediaItem ->
            result += BrowserMediaItem(
                BrowserMediaDescription.Builder()
                    .setMediaId(MediaId.forCollectionTrack(collectionKey, index))
                    .setTitle(mediaItem.mediaMetadata.title ?: "Unknown")
                    .setSubtitle(mediaItem.mediaMetadata.artist)
                    .setIconUri(mediaItem.mediaMetadata.artworkUri?.toString().toAutoArtworkUri())
                    .build(),
                BrowserMediaItem.FLAG_PLAYABLE
            )
        }

        return result
    }

    private suspend fun loadRecentMediaItems(): MutableList<BrowserMediaItem> {
        val activeItem = playerBinder?.let { binder ->
            withContext(Dispatchers.Main) {
                binder.player.currentMediaItem?.let { item ->
                    BrowserMediaItem(
                        BrowserMediaDescription.Builder()
                            .setMediaId(MediaId.forRecent(item.mediaId))
                            .setTitle(item.mediaMetadata.title ?: "ViMusic")
                            .setSubtitle(item.mediaMetadata.artist)
                            .setIconUri(item.mediaMetadata.artworkUri?.toString().toAutoArtworkUri())
                            .build(),
                        BrowserMediaItem.FLAG_PLAYABLE
                    )
                }
            }
        }
        if (activeItem != null) {
            return mutableListOf(activeItem)
        }

        val queued = Database.queue()
        val queuedCurrent = queued.firstOrNull { it.position != null } ?: queued.firstOrNull()
        if (queuedCurrent != null) {
            val item = queuedCurrent.mediaItem
            return mutableListOf(
                BrowserMediaItem(
                    BrowserMediaDescription.Builder()
                        .setMediaId(MediaId.forRecent(item.mediaId))
                        .setTitle(item.mediaMetadata.title ?: "ViMusic")
                        .setSubtitle(item.mediaMetadata.artist)
                        .setIconUri(item.mediaMetadata.artworkUri)
                        .build(),
                    BrowserMediaItem.FLAG_PLAYABLE
                )
            )
        }

        val fallbackSong = Database.songsByPlayTimeDesc().first().firstOrNull()
            ?: Database.favorites().first().firstOrNull()

        return if (fallbackSong != null) {
            mutableListOf(
                BrowserMediaItem(
                    BrowserMediaDescription.Builder()
                        .setMediaId(MediaId.forRecent(fallbackSong.id))
                        .setTitle(fallbackSong.title)
                        .setSubtitle(fallbackSong.artistsText)
                        .setIconUri(fallbackSong.thumbnailUrl.toAutoArtworkUri())
                        .build(),
                    BrowserMediaItem.FLAG_PLAYABLE
                )
            )
        } else {
            mutableListOf()
        }
    }

    private suspend fun loadSuggestedMediaItems(): MutableList<BrowserMediaItem> {
        val items = mutableListOf<BrowserMediaItem>()
        items += BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.favorites)
                .setTitle("Favorites")
                .setIconUri(uriFor(R.drawable.heart))
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )
        val songs = Database.songsByPlayTimeDesc().first().take(10)
        if (songs.isNotEmpty()) {
            lastSongs = songs
            items += shuffleBrowserMediaItem(MediaId.shuffle)
            items += songs.map { it.asBrowserMediaItem }
        }
        return items
    }

    private fun listChildrenExtras(): Bundle = bundleOf(
        CONTENT_STYLE_BROWSABLE_HINT to CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
        CONTENT_STYLE_PLAYABLE_HINT to CONTENT_STYLE_LIST_ITEM_HINT_VALUE
    )

    private fun gridBrowsableChildrenExtras(): Bundle = bundleOf(
        CONTENT_STYLE_BROWSABLE_HINT to CONTENT_STYLE_GRID_ITEM_HINT_VALUE,
        CONTENT_STYLE_PLAYABLE_HINT to CONTENT_STYLE_LIST_ITEM_HINT_VALUE
    )

    private fun groupExtras(
        groupTitle: String,
        childPlayableStyle: Int = CONTENT_STYLE_LIST_ITEM_HINT_VALUE
    ): Bundle = bundleOf(
        CONTENT_STYLE_GROUP_TITLE_HINT to groupTitle,
        CONTENT_STYLE_BROWSABLE_HINT to CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
        CONTENT_STYLE_PLAYABLE_HINT to childPlayableStyle
    )

    private fun String?.toAutoArtworkUri(size: Int = 512): Uri? {
        val raw = this?.takeIf { it.isNotBlank() } ?: return null
        val upgraded = raw
            .replace(YOUTUBE_WH_THUMBNAIL_REGEX, "=w$size-h$size")
            .replace(YOUTUBE_S_THUMBNAIL_REGEX, "=s$size")
        return upgraded.toUri()
    }

    private fun uriFor(@DrawableRes id: Int) = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(resources.getResourcePackageName(id))
        .appendPath(resources.getResourceTypeName(id))
        .appendPath(resources.getResourceEntryName(id))
        .build()

    private fun shuffleBrowserMediaItem(mediaId: String) = BrowserMediaItem(
        BrowserMediaDescription.Builder()
            .setMediaId(mediaId)
            .setTitle("Shuffle")
            .setIconUri(uriFor(R.drawable.shuffle))
            .build(),
        BrowserMediaItem.FLAG_PLAYABLE
    )

    private val quickPicksBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.quickPicks)
                .setTitle("Quick picks")
                .setIconUri(uriFor(R.drawable.sparkles))
                .setExtras(gridBrowsableChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val songsBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.songs)
                .setTitle("Songs")
                .setIconUri(uriFor(R.drawable.musical_notes))
                .setExtras(listChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val playlistsBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.playlists)
                .setTitle("Playlists")
                .setIconUri(uriFor(R.drawable.playlist))
                .setExtras(gridBrowsableChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val artistsBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.artists)
                .setTitle("Artists")
                .setIconUri(uriFor(R.drawable.person))
                .setExtras(gridBrowsableChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val albumsBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.albums)
                .setTitle("Albums")
                .setIconUri(uriFor(R.drawable.disc))
                .setExtras(gridBrowsableChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val Song.asBrowserMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.forSong(id))
                .setTitle(title)
                .setSubtitle(artistsText)
                .setIconUri(thumbnailUrl.toAutoArtworkUri())
                .build(),
            BrowserMediaItem.FLAG_PLAYABLE
        )

    private fun PlaylistPreview.asBrowsablePlaylistItem(
        isBlend: Boolean,
        coverUrl: String? = null,
        groupTitle: String? = null
    ): BrowserMediaItem {
        val builder = BrowserMediaDescription.Builder()
            .setMediaId(
                if (isBlend) MediaId.forBlendBrowse(playlist.id)
                else MediaId.forPlaylistBrowse(playlist.id)
            )
            .setTitle(playlist.name)
            .setSubtitle(
                if (isBlend) "Blend · $songCount songs" else "$songCount songs"
            )
            .setIconUri(
                coverUrl.toAutoArtworkUri() ?: uriFor(if (isBlend) R.drawable.sparkles else R.drawable.playlist)
            )
        builder.setExtras(
            if (groupTitle != null) groupExtras(groupTitle) else listChildrenExtras()
        )
        return BrowserMediaItem(builder.build(), BrowserMediaItem.FLAG_BROWSABLE)
    }

    private val Artist.asBrowsableMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.forArtistBrowse(id))
                .setTitle(name ?: "Artist")
                .setIconUri(thumbnailUrl.toAutoArtworkUri() ?: uriFor(R.drawable.person))
                .setExtras(listChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private val Album.asBrowsableMediaItem
        inline get() = BrowserMediaItem(
            BrowserMediaDescription.Builder()
                .setMediaId(MediaId.forAlbumBrowse(id))
                .setTitle(title ?: "Album")
                .setSubtitle(
                    listOfNotNull(
                        authorsText?.takeIf { it.isNotBlank() },
                        year?.takeIf { it.isNotBlank() }
                    ).joinToString(" · ").takeIf { it.isNotBlank() }
                )
                .setIconUri(thumbnailUrl.toAutoArtworkUri() ?: uriFor(R.drawable.disc))
                .setExtras(listChildrenExtras())
                .build(),
            BrowserMediaItem.FLAG_BROWSABLE
        )

    private inner class SessionCallback(private val binder: PlayerService.Binder) :
        MediaSession.Callback() {
        private val player: Player get() = binder.player
        private val cache: Cache get() = binder.cache

        override fun onPrepare() = binder.prepareOrLoadDefault()
        override fun onPlay() = binder.playOrResumeDefault()
        override fun onPause() = player.pause()
        override fun onStop() = player.pause()
        override fun onRewind() = player.seekToDefaultPosition()
        override fun onSkipToPrevious() {
            runCatching { player.forceSeekToPrevious() }
        }
        override fun onSkipToNext() {
            runCatching { player.forceSeekToNext() }
        }
        override fun onSeekTo(pos: Long) = player.seekTo(pos)
        override fun onSkipToQueueItem(id: Long) {
            runCatching { player.seekToDefaultPosition(id.toInt()) }
        }

        override fun onPrepareFromMediaId(mediaId: String?, extras: Bundle?) {
            loadFromMediaId(mediaId, playWhenReady = false)
        }

        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            loadFromMediaId(mediaId, playWhenReady = true)
        }

        override fun onPrepareFromSearch(query: String?, extras: Bundle?) {
            if (query.isNullOrBlank()) {
                binder.prepareOrLoadDefault()
            } else {
                binder.playFromSearchQuery(query, playWhenReady = false)
            }
        }

        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            binder.playFromSearchQuery(query, playWhenReady = true)
        }

        private fun loadFromMediaId(mediaId: String?, playWhenReady: Boolean) {
            val rawId = mediaId ?: return

            coroutineScope.launch {
                // 1. Quick picks song -> play song & start YouTube Radio just like QuickPicks.kt on phone
                if (rawId.startsWith("${MediaId.quickPickSong}/")) {
                    val videoId = rawId.substringAfter('/')
                    val mediaItem = quickPickMediaItems[videoId]
                        ?: Database.songOnce(videoId)?.asMediaItem
                        ?: return@launch

                    withContext(Dispatchers.Main) {
                        binder.stopLiveBlendSession()
                        binder.stopRadio()
                        if (playWhenReady) {
                            player.forcePlay(mediaItem)
                        } else {
                            player.setMediaItems(listOf(mediaItem), 0, androidx.media3.common.C.TIME_UNSET)
                            player.playWhenReady = false
                            player.prepare()
                        }
                        binder.setupRadio(NavigationEndpoint.Endpoint.Watch(videoId = mediaItem.mediaId))
                    }
                    return@launch
                }

                // 2. Browsed collection actions/tracks (Favorites, Offline, Local Playlist, Blend, Artist, Album, Remote)
                if (rawId.startsWith("${MediaId.collectionPlay}|")) {
                    val parts = rawId.split('|')
                    val collectionKey = parts.getOrNull(1) ?: return@launch
                    val action = parts.getOrNull(2) ?: return@launch

                    val loadedItems = resolveCollectionItems(collectionKey)
                    if (loadedItems.isEmpty()) return@launch

                    val (itemsToPlay, startIndex) = when (action) {
                        "play" -> loadedItems to 0
                        "shuffle" -> loadedItems.shuffled() to 0
                        else -> {
                            val idx = action.toIntOrNull()?.coerceIn(0, loadedItems.lastIndex) ?: 0
                            loadedItems to idx
                        }
                    }

                    val blendPlaylistId = when {
                        collectionKey.startsWith("${MediaId.blendBrowse}/") ->
                            collectionKey.substringAfter('/').toLongOrNull()
                        collectionKey.startsWith("${MediaId.playlistBrowse}/") ->
                            collectionKey.substringAfter('/').toLongOrNull()
                        else -> null
                    }
                    val blendRoom = blendPlaylistId?.let { Database.blendRoomOnce(it) }

                    withContext(Dispatchers.Main) {
                        binder.stopRadio()
                        if (playWhenReady) {
                            player.forcePlayAtIndex(itemsToPlay, startIndex)
                        } else {
                            player.setMediaItems(itemsToPlay, startIndex, androidx.media3.common.C.TIME_UNSET)
                            player.playWhenReady = false
                            player.prepare()
                        }
                        if (blendRoom != null && !blendRoom.hostSecret.isNullOrBlank()) {
                            binder.startLiveBlendSession(blendRoom)
                        } else {
                            binder.stopLiveBlendSession()
                        }
                    }
                    return@launch
                }

                // 3. Direct / legacy playable IDs (recent, songs, shuffle, favorites, offline, blends, playlists, albums)
                val data = rawId.split('/')
                var index = 0
                val category = data.getOrNull(0)
                val targetId = data.getOrNull(1)

                if (category == MediaId.recent) {
                    val alreadyLoaded = withContext(Dispatchers.Main) {
                        val currentId = player.currentMediaItem?.mediaId
                        if (currentId != null && (targetId == null || currentId == targetId)) {
                            if (player.playbackState == Player.STATE_IDLE) {
                                player.prepare()
                            }
                            if (playWhenReady) {
                                player.play()
                            }
                            true
                        } else {
                            false
                        }
                    }
                    if (alreadyLoaded) return@launch
                }

                val selectedPlaylistId = when (category) {
                    MediaId.blends, MediaId.playlists -> targetId?.toLongOrNull()
                    else -> null
                }
                val blendRoom = selectedPlaylistId?.let { Database.blendRoomOnce(it) }

                val mediaItems = when (category) {
                    MediaId.recent -> {
                        val songs = Database.songsByPlayTimeDesc().first().take(30).also { lastSongs = it }
                        val foundIndex = targetId?.let { id -> songs.indexOfFirst { it.id == id } } ?: -1
                        if (foundIndex >= 0) {
                            index = foundIndex
                            songs
                        } else {
                            val single = targetId?.let { Database.songOnce(it) }
                            when {
                                single != null -> listOf(single) + songs.filterNot { it.id == single.id }
                                songs.isNotEmpty() -> songs
                                else -> Database.favorites().first()
                            }
                        }
                    }

                    MediaId.blends -> selectedPlaylistId
                        ?.let { Database.playlistSongsOnce(it) }

                    MediaId.shuffle -> {
                        val songs = lastSongs.ifEmpty {
                            val sortBy = preferences.getEnum(songSortByKey, SongSortBy.DateAdded)
                            val sortOrder = preferences.getEnum(songSortOrderKey, SortOrder.Descending)
                            Database.songs(sortBy, sortOrder).first().take(MAX_LIBRARY_SONGS)
                                .also { lastSongs = it }
                        }
                        songs.shuffled()
                    }

                    MediaId.songs -> targetId?.let { songId ->
                        val songs = lastSongs.takeIf { list -> list.any { it.id == songId } }
                            ?: run {
                                val sortBy = preferences.getEnum(songSortByKey, SongSortBy.DateAdded)
                                val sortOrder = preferences.getEnum(songSortOrderKey, SortOrder.Descending)
                                Database.songs(sortBy, sortOrder).first().take(MAX_LIBRARY_SONGS)
                                    .also { lastSongs = it }
                            }
                        val foundIndex = songs.indexOfFirst { it.id == songId }
                        if (foundIndex >= 0) {
                            index = foundIndex
                            songs
                        } else {
                            val single = Database.songOnce(songId)
                            if (single != null) {
                                index = 0
                                listOf(single) + songs
                            } else {
                                songs
                            }
                        }
                    }

                    MediaId.favorites -> Database
                        .favorites()
                        .first()
                        .shuffled()

                    MediaId.offline -> Database
                        .songsWithContentLength()
                        .first()
                        .filter { song ->
                            song.contentLength?.let {
                                cache.isCached(song.song.id, 0, it)
                            } ?: false
                        }
                        .map(SongWithContentLength::song)
                        .shuffled()

                    MediaId.playlists -> selectedPlaylistId
                        ?.let(Database::playlistWithSongs)
                        ?.first()
                        ?.songs
                        ?.let { if (blendRoom != null) it else it.shuffled() }

                    MediaId.albums -> targetId
                        ?.let(Database::albumSongs)
                        ?.first()

                    else -> emptyList()
                }?.map(Song::asMediaItem) ?: return@launch

                if (mediaItems.isEmpty()) return@launch

                withContext(Dispatchers.Main) {
                    binder.stopRadio()
                    val safeIndex = index.coerceIn(0, mediaItems.size - 1)
                    if (playWhenReady) {
                        player.forcePlayAtIndex(mediaItems, safeIndex)
                    } else {
                        player.setMediaItems(mediaItems, safeIndex, androidx.media3.common.C.TIME_UNSET)
                        player.playWhenReady = false
                        player.prepare()
                    }
                    if (blendRoom != null && !blendRoom.hostSecret.isNullOrBlank()) {
                        binder.startLiveBlendSession(blendRoom)
                    } else {
                        binder.stopLiveBlendSession()
                    }
                }
            }
        }

        private suspend fun resolveCollectionItems(collectionKey: String): List<MediaItem> {
            cachedCollectionItems[collectionKey]?.takeIf { it.isNotEmpty() }?.let { return it }

            return when {
                collectionKey == MediaId.favoritesBrowse -> Database.favorites().first().map(Song::asMediaItem)

                collectionKey == MediaId.offlineBrowse -> Database.songsWithContentLength().first()
                    .filter { song ->
                        song.contentLength?.let { cache.isCached(song.song.id, 0, it) } ?: false
                    }
                    .map { it.song.asMediaItem }

                collectionKey.startsWith("${MediaId.playlistBrowse}/") ||
                    collectionKey.startsWith("${MediaId.blendBrowse}/") -> {
                    val id = collectionKey.substringAfter('/').toLongOrNull() ?: return emptyList()
                    Database.playlistSongsOnce(id).map(Song::asMediaItem)
                }

                collectionKey.startsWith("${MediaId.artistBrowse}/") -> {
                    val id = collectionKey.substringAfter('/')
                    val local = Database.artistSongs(id).first()
                    if (local.isNotEmpty()) {
                        local.map(Song::asMediaItem)
                    } else {
                        withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
                            Innertube.artistPage(BrowseBody(browseId = id))?.getOrNull()?.songs
                        }.orEmpty().map { it.asMediaItem }
                    }
                }

                collectionKey.startsWith("${MediaId.remoteArtistBrowse}/") -> {
                    val id = collectionKey.substringAfter('/')
                    withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
                        Innertube.artistPage(BrowseBody(browseId = id))?.getOrNull()?.songs
                    }.orEmpty().map { it.asMediaItem }
                }

                collectionKey.startsWith("${MediaId.albumBrowse}/") -> {
                    val id = collectionKey.substringAfter('/')
                    val local = Database.albumSongs(id).first()
                    if (local.isNotEmpty()) {
                        local.map(Song::asMediaItem)
                    } else {
                        withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
                            Innertube.albumPage(BrowseBody(browseId = id))?.getOrNull()?.songsPage?.items
                        }.orEmpty().map { it.asMediaItem }
                    }
                }

                collectionKey.startsWith("${MediaId.remoteAlbumBrowse}/") -> {
                    val id = collectionKey.substringAfter('/')
                    withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
                        Innertube.albumPage(BrowseBody(browseId = id))?.getOrNull()?.songsPage?.items
                    }.orEmpty().map { it.asMediaItem }
                }

                collectionKey.startsWith("${MediaId.remotePlaylistBrowse}/") -> {
                    val id = collectionKey.substringAfter('/')
                    val normalized = if (id.startsWith("VL")) id else "VL$id"
                    withTimeoutOrNull(REMOTE_BROWSE_TIMEOUT_MS) {
                        Innertube.playlistPage(BrowseBody(browseId = normalized))?.getOrNull()?.songsPage?.items
                    }.orEmpty().map { it.asMediaItem }
                }

                else -> emptyList()
            }.also { resolved ->
                if (resolved.isNotEmpty()) {
                    cachedCollectionItems[collectionKey] = resolved
                }
            }
        }
    }

    private object MediaId {
        const val root = "root"
        const val recent = "recent"
        const val suggested = "suggested"

        const val quickPicks = "quick_picks"
        const val quickPickSong = "qp_song"
        const val songs = "songs"
        const val playlists = "playlists"
        const val artists = "artists"
        const val albums = "albums"
        const val blends = "blends"

        const val favorites = "favorites"
        const val offline = "offline"
        const val shuffle = "shuffle"

        const val favoritesBrowse = "browse_favorites"
        const val offlineBrowse = "browse_offline"
        const val playlistBrowse = "browse_playlist"
        const val blendBrowse = "browse_blend"
        const val artistBrowse = "browse_artist"
        const val albumBrowse = "browse_album"
        const val remoteArtistBrowse = "browse_remote_artist"
        const val remoteAlbumBrowse = "browse_remote_album"
        const val remotePlaylistBrowse = "browse_remote_playlist"

        const val collectionPlay = "col"

        fun forRecent(id: String) = "$recent/$id"
        fun forQuickPickSong(id: String) = "$quickPickSong/$id"
        fun forSong(id: String) = "$songs/$id"
        fun forPlaylistBrowse(id: Long) = "$playlistBrowse/$id"
        fun forBlendBrowse(id: Long) = "$blendBrowse/$id"
        fun forArtistBrowse(id: String) = "$artistBrowse/$id"
        fun forAlbumBrowse(id: String) = "$albumBrowse/$id"
        fun forRemoteArtistBrowse(id: String) = "$remoteArtistBrowse/$id"
        fun forRemoteAlbumBrowse(id: String) = "$remoteAlbumBrowse/$id"
        fun forRemotePlaylistBrowse(id: String) = "$remotePlaylistBrowse/$id"

        fun forCollectionAction(collectionKey: String, action: String) =
            "$collectionPlay|$collectionKey|$action"

        fun forCollectionTrack(collectionKey: String, index: Int) =
            "$collectionPlay|$collectionKey|$index"
    }

    private companion object {
        val YOUTUBE_WH_THUMBNAIL_REGEX = Regex("=w\\d+-h\\d+")
        val YOUTUBE_S_THUMBNAIL_REGEX = Regex("=s\\d+")
        const val DEFAULT_QUICK_PICKS_SEED_ID = "J7p4bzqLvCw"
        const val QUICK_PICKS_CACHE_TTL_MS = 10 * 60 * 1000L
        const val REMOTE_BROWSE_TIMEOUT_MS = 4_500L
        const val MAX_LIBRARY_SONGS = 100
        const val MAX_COLLECTION_SONGS = 100

        const val EXTRA_RECENT = "android.service.media.extra.RECENT"
        const val EXTRA_SUGGESTED = "android.service.media.extra.SUGGESTED"
        const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        const val CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        const val CONTENT_STYLE_GROUP_TITLE_HINT = "android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT"
        const val CONTENT_STYLE_LIST_ITEM_HINT_VALUE = 1
        const val CONTENT_STYLE_GRID_ITEM_HINT_VALUE = 2
        const val SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
        const val EXTRA_RESERVE_SLOT_SKIP_TO_PREV =
            "android.media.playback.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_PREVIOUS"
        const val EXTRA_RESERVE_SLOT_SKIP_TO_NEXT =
            "android.media.playback.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_NEXT"
        const val EXTRA_CAR_RESERVE_SLOT_SKIP_TO_PREV =
            "com.google.android.gms.car.media.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_PREVIOUS"
        const val EXTRA_CAR_RESERVE_SLOT_SKIP_TO_NEXT =
            "com.google.android.gms.car.media.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_NEXT"

        val CAR_CLIENT_PACKAGES = setOf(
            "com.google.android.projection.gearhead",
            "com.google.android.apps.maps",
            "com.google.android.carassistant",
            "com.android.car.media",
            "com.google.android.auto.test"
        )

        val ALLOWED_CLIENT_PACKAGES = setOf(
            "com.google.android.projection.gearhead",
            "com.google.android.apps.maps",
            "com.google.android.googlequicksearchbox",
            "com.google.android.carassistant",
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.bluetooth",
            "com.android.car.media",
            "com.google.android.gms",
            "com.google.android.auto.test"
        )
    }
}
