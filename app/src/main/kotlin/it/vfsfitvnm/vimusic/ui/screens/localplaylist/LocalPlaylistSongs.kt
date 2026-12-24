package it.vfsfitvnm.vimusic.ui.screens.localplaylist

import android.text.format.DateFormat
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.vfsfitvnm.compose.persist.persist
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.bodies.BrowseBody
import it.vfsfitvnm.innertube.requests.playlistPage
import it.vfsfitvnm.compose.reordering.ReorderingLazyColumn
import it.vfsfitvnm.compose.reordering.animateItemPlacement
import it.vfsfitvnm.compose.reordering.draggedItem
import it.vfsfitvnm.compose.reordering.rememberReorderingState
import it.vfsfitvnm.compose.reordering.reorder
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.LocalPlayerAwareWindowInsets
import it.vfsfitvnm.vimusic.LocalPlayerServiceBinder
import it.vfsfitvnm.vimusic.R
import it.vfsfitvnm.vimusic.blend.BlendApiClient
import it.vfsfitvnm.vimusic.blend.BlendSyncManager
import it.vfsfitvnm.vimusic.models.BlendRoom
import it.vfsfitvnm.vimusic.models.PlaylistWithSongs
import it.vfsfitvnm.vimusic.models.Song
import it.vfsfitvnm.vimusic.models.SongPlaylistMap
import it.vfsfitvnm.vimusic.query
import it.vfsfitvnm.vimusic.transaction
import it.vfsfitvnm.vimusic.ui.components.LocalMenuState
import it.vfsfitvnm.vimusic.ui.components.themed.ConfirmationDialog
import it.vfsfitvnm.vimusic.ui.components.themed.FloatingActionsContainerWithScrollToTop
import it.vfsfitvnm.vimusic.ui.components.themed.Header
import it.vfsfitvnm.vimusic.ui.components.themed.HeaderIconButton
import it.vfsfitvnm.vimusic.ui.components.themed.HostSourcePickerDialog
import it.vfsfitvnm.vimusic.ui.components.themed.IconButton
import it.vfsfitvnm.vimusic.ui.components.themed.InPlaylistMediaItemMenu
import it.vfsfitvnm.vimusic.ui.components.themed.Menu
import it.vfsfitvnm.vimusic.ui.components.themed.MenuEntry
import it.vfsfitvnm.vimusic.ui.components.themed.SecondaryTextButton
import it.vfsfitvnm.vimusic.ui.components.themed.TextFieldDialog
import it.vfsfitvnm.vimusic.ui.components.themed.copyBlendLink
import it.vfsfitvnm.vimusic.ui.components.themed.shareBlendLink
import it.vfsfitvnm.vimusic.ui.items.SongItem
import it.vfsfitvnm.vimusic.ui.styling.Dimensions
import it.vfsfitvnm.vimusic.ui.styling.LocalAppearance
import it.vfsfitvnm.vimusic.ui.styling.px
import it.vfsfitvnm.vimusic.utils.asMediaItem
import it.vfsfitvnm.vimusic.utils.completed
import it.vfsfitvnm.vimusic.utils.enqueue
import it.vfsfitvnm.vimusic.utils.forcePlayAtIndex
import it.vfsfitvnm.vimusic.utils.forcePlayFromBeginning
import it.vfsfitvnm.vimusic.utils.medium
import it.vfsfitvnm.vimusic.utils.secondary
import it.vfsfitvnm.vimusic.utils.semiBold
import it.vfsfitvnm.vimusic.utils.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal fun formatBlendSyncTime(
    lastSyncedAtMs: Long,
    nowMs: Long = System.currentTimeMillis(),
    timeFormatter: (Long) -> String
): String {
    val diffMs = (nowMs - lastSyncedAtMs).coerceAtLeast(0L)
    val diffMin = diffMs / 60_000L
    if (diffMin < 1L) return "just now"
    if (diffMin < 60L) return "${diffMin}m ago"

    val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
    val syncCal = Calendar.getInstance().apply { timeInMillis = lastSyncedAtMs }
    val sameYear = nowCal.get(Calendar.YEAR) == syncCal.get(Calendar.YEAR)
    val dayDiff = nowCal.get(Calendar.DAY_OF_YEAR) - syncCal.get(Calendar.DAY_OF_YEAR)

    return when {
        sameYear && dayDiff == 0 -> "today at ${timeFormatter(lastSyncedAtMs)}"
        sameYear && dayDiff == 1 -> "yesterday at ${timeFormatter(lastSyncedAtMs)}"
        else -> SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(lastSyncedAtMs))
    }
}

internal fun resolveBlendPeopleCount(
    room: BlendRoom,
    livePeopleCount: Int?
): Int? {
    room.syncedPeopleCount?.takeIf { it > 0 }?.let { return it }
    livePeopleCount?.takeIf { it > 0 }?.let { return it }
    val fromSummary = room.contributorSummary
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.distinctBy { it.lowercase(Locale.ROOT) }
        ?.size
    return fromSummary?.takeIf { it > 0 }
}

@ExperimentalAnimationApi
@ExperimentalFoundationApi
@Composable
fun LocalPlaylistSongs(
    playlistId: Long,
    onDelete: () -> Unit,
) {
    val (colorPalette, typography) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var playlistWithSongs by persist<PlaylistWithSongs?>("localPlaylist/$playlistId/playlistWithSongs")
    var blendRoom by persist<BlendRoom?>("localPlaylist/$playlistId/blendRoom")

    LaunchedEffect(Unit) {
        Database.playlistWithSongs(playlistId).filterNotNull().collect { playlistWithSongs = it }
    }

    LaunchedEffect(Unit) {
        Database.blendRoom(playlistId).collect { blendRoom = it }
    }

    var isSyncingBlend by rememberSaveable { mutableStateOf(false) }
    var syncStatusText by rememberSaveable { mutableStateOf<String?>(null) }
    var isPickingHostSource by rememberSaveable { mutableStateOf(false) }
    var syncClockNowMs by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(blendRoom?.lastSyncedAt) {
        syncClockNowMs = System.currentTimeMillis()
        if (blendRoom?.lastSyncedAt != null) {
            while (isActive) {
                delay(30_000L)
                syncClockNowMs = System.currentTimeMillis()
            }
        }
    }

    val activeLiveBlendPlaylistId = binder?.activeLiveBlendPlaylistId?.collectAsState()?.value
    val liveBlendStatus = binder?.liveBlendStatus?.collectAsState()?.value
    val isThisBlendLive = blendRoom != null && activeLiveBlendPlaylistId == playlistId

    fun triggerBlendSync() {
        if (isSyncingBlend) return
        isSyncingBlend = true
        syncStatusText = "Syncing blend..."
        coroutineScope.launch {
            val result = BlendSyncManager.syncBlend(playlistId) { progress ->
                syncStatusText = progress
            }
            isSyncingBlend = false
            syncStatusText = null
            result.fold(
                onSuccess = { summary ->
                    val peopleNote = if (summary.contributorCount > 0) {
                        " • ${summary.contributorCount} ${if (summary.contributorCount == 1) "person" else "people"}"
                    } else ""
                    val sharedNote = if (summary.sharedSongs > 0) {
                        " (${summary.sharedSongs} shared)"
                    } else ""
                    val emptyNote = if (summary.emptySubmissions.isNotEmpty()) {
                        " • Couldn't load: ${summary.emptySubmissions.joinToString(", ")}"
                    } else ""
                    context.toast("Blend synced: ${summary.totalSongs} songs$peopleNote$sharedNote$emptyNote")
                },
                onFailure = { err ->
                    context.toast(err.message ?: "Failed to sync Blend")
                }
            )
        }
    }

    val lazyListState = rememberLazyListState()

    val reorderingState = rememberReorderingState(
        lazyListState = lazyListState,
        key = playlistWithSongs?.songs ?: emptyList<Any>(),
        onDragEnd = { fromIndex, toIndex ->
            query {
                Database.move(playlistId, fromIndex, toIndex)
            }
        },
        extraItemCount = if (blendRoom != null) 2 else 1
    )

    if (isPickingHostSource) {
        blendRoom?.let { room ->
            HostSourcePickerDialog(
                currentSourceType = room.hostSourceType,
                currentPlaylistId = room.hostSourcePlaylistId,
                onDismiss = { isPickingHostSource = false },
                onSelect = { option ->
                    coroutineScope.launch {
                        withContext(Dispatchers.IO) {
                            Database.upsert(
                                room.copy(
                                    hostSourceType = option.sourceType(),
                                    hostSourcePlaylistId = option.playlistId()
                                )
                            )
                        }
                        triggerBlendSync()
                    }
                }
            )
        }
    }

    var isRenaming by rememberSaveable {
        mutableStateOf(false)
    }

    if (isRenaming) {
        TextFieldDialog(
            hintText = "Enter the playlist name",
            initialTextInput = playlistWithSongs?.playlist?.name ?: "",
            onDismiss = { isRenaming = false },
            onDone = { text ->
                query {
                    playlistWithSongs?.playlist?.copy(name = text)?.let(Database::update)
                }
                val room = blendRoom
                if (room?.hostSecret != null) {
                    coroutineScope.launch {
                        BlendApiClient.updateRoom(
                            serverUrl = room.serverUrl,
                            code = room.roomCode,
                            hostSecret = room.hostSecret,
                            name = text
                        )
                    }
                }
            }
        )
    }

    var isDeleting by rememberSaveable {
        mutableStateOf(false)
    }

    if (isDeleting) {
        ConfirmationDialog(
            text = "Do you really want to delete this playlist?",
            onDismiss = { isDeleting = false },
            onConfirm = {
                query {
                    playlistWithSongs?.playlist?.let(Database::delete)
                }
                onDelete()
            }
        )
    }

    val thumbnailSizeDp = Dimensions.thumbnails.song
    val thumbnailSizePx = thumbnailSizeDp.px

    val rippleIndication = rememberRipple(bounded = false)

    Box {
        ReorderingLazyColumn(
            reorderingState = reorderingState,
            contentPadding = LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Vertical + WindowInsetsSides.End).asPaddingValues(),
            modifier = Modifier
                .background(colorPalette.background0)
                .fillMaxSize()
        ) {
            item(
                key = "header",
                contentType = 0
            ) {
                Header(
                    title = playlistWithSongs?.playlist?.name ?: "Unknown",
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                ) {
                    SecondaryTextButton(
                        text = "Enqueue",
                        enabled = playlistWithSongs?.songs?.isNotEmpty() == true,
                        onClick = {
                            playlistWithSongs?.songs
                                ?.map(Song::asMediaItem)
                                ?.let { mediaItems ->
                                    binder?.player?.enqueue(mediaItems)
                                    blendRoom?.takeIf { !it.hostSecret.isNullOrBlank() }?.let { room ->
                                        binder?.startLiveBlendSession(room)
                                    }
                                }
                        }
                    )

                    Spacer(
                        modifier = Modifier
                            .weight(1f)
                    )

                    HeaderIconButton(
                        icon = R.drawable.ellipsis_horizontal,
                        color = colorPalette.text,
                        onClick = {
                            menuState.display {
                                Menu {
                                    blendRoom?.let { room ->
                                        MenuEntry(
                                            icon = R.drawable.sync,
                                            text = if (isSyncingBlend) "Syncing..." else "Sync Blend",
                                            onClick = {
                                                menuState.hide()
                                                triggerBlendSync()
                                            }
                                        )

                                        MenuEntry(
                                            icon = R.drawable.share_social,
                                            text = "Share invite link",
                                            onClick = {
                                                menuState.hide()
                                                shareBlendLink(
                                                    context = context,
                                                    blendName = playlistWithSongs?.playlist?.name ?: "Blend",
                                                    shareUrl = room.shareUrl
                                                )
                                            }
                                        )

                                        MenuEntry(
                                            icon = R.drawable.link,
                                            text = "Copy invite link",
                                            onClick = {
                                                menuState.hide()
                                                copyBlendLink(context, room.shareUrl)
                                            }
                                        )

                                        MenuEntry(
                                            icon = R.drawable.person,
                                            text = "Change my playlist",
                                            secondaryText = when (room.hostSourceType) {
                                                BlendRoom.HOST_SOURCE_FAVORITES -> "Currently: Favorites (Liked Songs)"
                                                BlendRoom.HOST_SOURCE_NONE -> "Currently: None"
                                                else -> "Currently: Custom local playlist"
                                            },
                                            onClick = {
                                                menuState.hide()
                                                isPickingHostSource = true
                                            }
                                        )
                                    }

                                    playlistWithSongs?.playlist?.browseId?.let { browseId ->
                                        MenuEntry(
                                            icon = R.drawable.sync,
                                            text = "Sync",
                                            onClick = {
                                                menuState.hide()
                                                transaction {
                                                    runBlocking(Dispatchers.IO) {
                                                        withContext(Dispatchers.IO) {
                                                            Innertube.playlistPage(BrowseBody(browseId = browseId))
                                                                ?.completed()
                                                        }
                                                    }?.getOrNull()?.let { remotePlaylist ->
                                                        Database.clearPlaylist(playlistId)

                                                        remotePlaylist.songsPage
                                                            ?.items
                                                            ?.map(Innertube.SongItem::asMediaItem)
                                                            ?.onEach(Database::insert)
                                                            ?.mapIndexed { position, mediaItem ->
                                                                SongPlaylistMap(
                                                                    songId = mediaItem.mediaId,
                                                                    playlistId = playlistId,
                                                                    position = position
                                                                )
                                                            }?.let(Database::insertSongPlaylistMaps)
                                                    }
                                                }
                                            }
                                        )
                                    }

                                    MenuEntry(
                                        icon = R.drawable.pencil,
                                        text = "Rename",
                                        onClick = {
                                            menuState.hide()
                                            isRenaming = true
                                        }
                                    )

                                    MenuEntry(
                                        icon = R.drawable.trash,
                                        text = "Delete",
                                        onClick = {
                                            menuState.hide()
                                            isDeleting = true
                                        }
                                    )
                                }
                            }
                        }
                    )
                }
            }

            blendRoom?.let { room ->
                item(
                    key = "blend_banner",
                    contentType = 1
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .background(colorPalette.background1, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        val liveLine = if (isThisBlendLive) {
                            liveBlendStatus?.let { st ->
                                "LIVE • ${st.onlineCount} online • Skip ${st.skipCount}/${st.skipThreshold}"
                            } ?: "LIVE • Syncing Now Playing to Blend room"
                        } else null

                        BasicText(
                            text = syncStatusText
                                ?: liveLine
                                ?: room.contributorSummary?.let { "Blend • $it" }
                                ?: "Blend • Share link so friends can add playlists",
                            style = typography.xxs.medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        val peopleCount = resolveBlendPeopleCount(
                            room = room,
                            livePeopleCount = if (isThisBlendLive) liveBlendStatus?.peopleCount else null
                        )
                        val peoplePart = peopleCount?.let { count ->
                            "$count ${if (count == 1) "person" else "people"}"
                        }
                        val lastSyncPart = room.lastSyncedAt?.let { syncedAt ->
                            val timeFormat = DateFormat.getTimeFormat(context)
                            "Last synced ${formatBlendSyncTime(syncedAt, syncClockNowMs) { timeFormat.format(Date(it)) }}"
                        } ?: "Not synced yet"
                        val syncMetaLine = listOfNotNull(peoplePart, lastSyncPart).joinToString(" • ")

                        BasicText(
                            text = syncMetaLine,
                            style = typography.xxs.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            SecondaryTextButton(
                                text = if (isSyncingBlend) "Syncing..." else "Sync",
                                enabled = !isSyncingBlend,
                                onClick = { triggerBlendSync() }
                            )

                            if (!room.hostSecret.isNullOrBlank()) {
                                SecondaryTextButton(
                                    text = if (isThisBlendLive) "Stop live" else "Go live",
                                    onClick = {
                                        if (isThisBlendLive) {
                                            binder?.stopLiveBlendSession()
                                            context.toast("Live Blend broadcast stopped")
                                        } else {
                                            binder?.startLiveBlendSession(room)
                                            context.toast("Live Now Playing sync started")
                                        }
                                    }
                                )
                            }

                            SecondaryTextButton(
                                text = "Share link",
                                onClick = {
                                    shareBlendLink(
                                        context = context,
                                        blendName = playlistWithSongs?.playlist?.name ?: "Blend",
                                        shareUrl = room.shareUrl
                                    )
                                }
                            )

                            SecondaryTextButton(
                                text = "My playlist",
                                enabled = !isSyncingBlend,
                                onClick = { isPickingHostSource = true }
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                items = playlistWithSongs?.songs ?: emptyList(),
                key = { _, song -> song.id },
                contentType = { _, song -> song },
            ) { index, song ->
                SongItem(
                    song = song,
                    thumbnailSizePx = thumbnailSizePx,
                    thumbnailSizeDp = thumbnailSizeDp,
                    trailingContent = {
                        IconButton(
                            icon = R.drawable.reorder,
                            color = colorPalette.textDisabled,
                            indication = rippleIndication,
                            onClick = {},
                            modifier = Modifier
                                .reorder(reorderingState = reorderingState, index = index)
                                .size(18.dp)
                        )
                    },
                    modifier = Modifier
                        .combinedClickable(
                            onLongClick = {
                                menuState.display {
                                    InPlaylistMediaItemMenu(
                                        playlistId = playlistId,
                                        positionInPlaylist = index,
                                        song = song,
                                        onDismiss = menuState::hide
                                    )
                                }
                            },
                            onClick = {
                                playlistWithSongs?.songs
                                    ?.map(Song::asMediaItem)
                                    ?.let { mediaItems ->
                                        binder?.stopRadio()
                                        binder?.player?.forcePlayAtIndex(mediaItems, index)
                                        blendRoom?.takeIf { !it.hostSecret.isNullOrBlank() }?.let { room ->
                                            binder?.startLiveBlendSession(room)
                                        }
                                    }
                            }
                        )
                        .animateItemPlacement(reorderingState = reorderingState)
                        .draggedItem(reorderingState = reorderingState, index = index)
                )
            }
        }

        FloatingActionsContainerWithScrollToTop(
            lazyListState = lazyListState,
            iconId = R.drawable.shuffle,
            visible = !reorderingState.isDragging,
            onClick = {
                playlistWithSongs?.songs?.let { songs ->
                    if (songs.isNotEmpty()) {
                        binder?.stopRadio()
                        binder?.player?.forcePlayFromBeginning(
                            songs.shuffled().map(Song::asMediaItem)
                        )
                        blendRoom?.takeIf { !it.hostSecret.isNullOrBlank() }?.let { room ->
                            binder?.startLiveBlendSession(room)
                        }
                    }
                }
            }
        )
    }
}
