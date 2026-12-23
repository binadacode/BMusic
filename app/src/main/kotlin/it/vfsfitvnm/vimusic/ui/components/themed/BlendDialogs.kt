package it.vfsfitvnm.vimusic.ui.components.themed

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.blend.BlendApiClient
import it.vfsfitvnm.vimusic.blend.BlendHostAvatarStore
import it.vfsfitvnm.vimusic.blend.BlendSyncManager
import it.vfsfitvnm.vimusic.models.BlendRoom
import it.vfsfitvnm.vimusic.models.Playlist
import it.vfsfitvnm.vimusic.models.PlaylistPreview
import it.vfsfitvnm.vimusic.ui.styling.LocalAppearance
import it.vfsfitvnm.vimusic.utils.blendHostNameKey
import it.vfsfitvnm.vimusic.utils.blendServerUrlKey
import it.vfsfitvnm.vimusic.utils.medium
import it.vfsfitvnm.vimusic.utils.preferences
import it.vfsfitvnm.vimusic.utils.rememberPreference
import it.vfsfitvnm.vimusic.utils.secondary
import it.vfsfitvnm.vimusic.utils.semiBold
import it.vfsfitvnm.vimusic.utils.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class HostSourceOption {
    object Favorites : HostSourceOption()
    object None : HostSourceOption()
    data class LocalPlaylist(val id: Long, val name: String, val songCount: Int) : HostSourceOption()

    fun label(): String = when (this) {
        Favorites -> "Favorites (Liked Songs)"
        None -> "None (only web submissions)"
        is LocalPlaylist -> "$name ($songCount songs)"
    }

    fun sourceType(): String = when (this) {
        Favorites -> BlendRoom.HOST_SOURCE_FAVORITES
        None -> BlendRoom.HOST_SOURCE_NONE
        is LocalPlaylist -> BlendRoom.HOST_SOURCE_PLAYLIST
    }

    fun playlistId(): Long? = when (this) {
        is LocalPlaylist -> id
        else -> null
    }
}

fun shareBlendLink(context: Context, blendName: String, shareUrl: String) {
    val sendIntent = Intent().apply {
        action = Intent.ACTION_SEND
        type = "text/plain"
        putExtra(
            Intent.EXTRA_TEXT,
            "Add your Spotify or YouTube Music playlist to \"$blendName\": $shareUrl"
        )
    }
    context.startActivity(Intent.createChooser(sendIntent, "Share Blend link"))
}

fun copyBlendLink(context: Context, shareUrl: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("ViMusic Blend Link", shareUrl))
    context.toast("Blend link copied")
}

@Composable
fun HostSourcePickerDialog(
    currentSourceType: String,
    currentPlaylistId: Long?,
    onDismiss: () -> Unit,
    onSelect: (HostSourceOption) -> Unit
) {
    val playlists by remember {
        Database.nonBlendPlaylistPreviews()
    }.collectAsState(initial = emptyList())

    val options = remember(playlists) {
        buildList<HostSourceOption> {
            add(HostSourceOption.Favorites)
            playlists.forEach { preview: PlaylistPreview ->
                add(
                    HostSourceOption.LocalPlaylist(
                        id = preview.playlist.id,
                        name = preview.playlist.name,
                        songCount = preview.songCount
                    )
                )
            }
            add(HostSourceOption.None)
        }
    }

    val selected: HostSourceOption = when (currentSourceType) {
        BlendRoom.HOST_SOURCE_NONE -> HostSourceOption.None
        BlendRoom.HOST_SOURCE_PLAYLIST -> options.firstOrNull {
            it is HostSourceOption.LocalPlaylist && it.id == currentPlaylistId
        } ?: HostSourceOption.Favorites
        else -> HostSourceOption.Favorites
    }

    ValueSelectorDialog(
        onDismiss = onDismiss,
        title = "Your playlist in this Blend",
        selectedValue = selected,
        values = options,
        onValueSelected = onSelect,
        valueText = { it.label() }
    )
}

@Composable
fun CreateBlendDialog(
    onDismiss: () -> Unit,
    onBlendCreated: (playlist: Playlist, shareUrl: String) -> Unit
) {
    val context = LocalContext.current
    val (colorPalette, typography) = LocalAppearance.current
    val coroutineScope = rememberCoroutineScope()

    var savedServerUrl by rememberPreference(blendServerUrlKey, BlendApiClient.DEFAULT_SERVER_URL)
    val savedHostName by rememberPreference(blendHostNameKey, "Host")

    var blendName by remember { mutableStateOf("") }
    var serverUrlInput by remember { mutableStateOf(savedServerUrl.ifBlank { BlendApiClient.DEFAULT_SERVER_URL }) }
    var hostSource by remember { mutableStateOf<HostSourceOption>(HostSourceOption.Favorites) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var isCreating by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    if (showSourcePicker) {
        HostSourcePickerDialog(
            currentSourceType = hostSource.sourceType(),
            currentPlaylistId = hostSource.playlistId(),
            onDismiss = { showSourcePicker = false },
            onSelect = { hostSource = it }
        )
    }

    DefaultDialog(
        onDismiss = { if (!isCreating) onDismiss() },
        horizontalAlignment = Alignment.Start
    ) {
        BasicText(
            text = "Create Blend",
            style = typography.s.semiBold
        )

        Spacer(modifier = Modifier.height(12.dp))

        BasicText(
            text = "Blend name",
            style = typography.xxs.secondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        BasicTextField(
            value = blendName,
            onValueChange = {
                blendName = it
                errorMessage = null
            },
            singleLine = true,
            textStyle = typography.xs.medium,
            cursorBrush = SolidColor(colorPalette.text),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorPalette.background2, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (blendName.isEmpty()) {
                        BasicText(
                            text = "Road Trip 2026",
                            style = typography.xs.secondary
                        )
                    }
                    inner()
                }
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        BasicText(
            text = "Blend server URL",
            style = typography.xxs.secondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        BasicTextField(
            value = serverUrlInput,
            onValueChange = {
                serverUrlInput = it
                errorMessage = null
            },
            singleLine = true,
            textStyle = typography.xs.medium,
            cursorBrush = SolidColor(colorPalette.text),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorPalette.background2, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (serverUrlInput.isEmpty()) {
                        BasicText(
                            text = BlendApiClient.DEFAULT_SERVER_URL,
                            style = typography.xs.secondary
                        )
                    }
                    inner()
                }
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        BasicText(
            text = "Your playlist (1st in blend)",
            style = typography.xxs.secondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .background(colorPalette.background2, RoundedCornerShape(8.dp))
                .clickable(enabled = !isCreating) { showSourcePicker = true }
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            BasicText(
                text = hostSource.label(),
                style = typography.xs.medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            BasicText(
                text = "Change",
                style = typography.xxs.semiBold.copy(color = colorPalette.accent)
            )
        }

        errorMessage?.let { err ->
            Spacer(modifier = Modifier.height(10.dp))
            BasicText(
                text = err,
                style = typography.xxs.copy(color = colorPalette.red)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            DialogTextButton(
                text = "Cancel",
                enabled = !isCreating,
                onClick = onDismiss
            )

            DialogTextButton(
                text = if (isCreating) "Creating..." else "Create",
                primary = true,
                enabled = !isCreating && blendName.trim().isNotEmpty() && serverUrlInput.trim().isNotEmpty(),
                onClick = {
                    val normalizedUrl = BlendApiClient.normalizeServerUrl(serverUrlInput)
                    if (normalizedUrl.isEmpty()) {
                        errorMessage = "Enter your Blend server URL"
                        return@DialogTextButton
                    }
                    isCreating = true
                    errorMessage = null
                    savedServerUrl = normalizedUrl

                    coroutineScope.launch {
                        val customHostAvatar = BlendHostAvatarStore
                            .loadCustomHostAvatar(context.preferences)
                            ?.let(BlendHostAvatarStore::toBlendAvatarDto)
                        val createResult = BlendApiClient.createRoom(
                            serverUrl = normalizedUrl,
                            name = blendName.trim(),
                            hostName = savedHostName.ifBlank { "Host" },
                            hostAvatar = customHostAvatar
                        )

                        createResult.fold(
                            onSuccess = { remoteRoom ->
                                val createdPlaylist = withContext(Dispatchers.IO) {
                                    val newId = Database.insert(Playlist(name = remoteRoom.name))
                                    Database.upsert(
                                        BlendRoom(
                                            playlistId = newId,
                                            serverUrl = normalizedUrl,
                                            roomCode = remoteRoom.code,
                                            hostSecret = remoteRoom.hostSecret,
                                            hostSourceType = hostSource.sourceType(),
                                            hostSourcePlaylistId = hostSource.playlistId()
                                        )
                                    )
                                    Playlist(id = newId, name = remoteRoom.name)
                                }

                                // Populate host's chosen playlist (Favorites by default) immediately
                                BlendSyncManager.syncBlend(createdPlaylist.id)

                                isCreating = false
                                onDismiss()
                                onBlendCreated(createdPlaylist, remoteRoom.shareUrl)
                            },
                            onFailure = { err ->
                                isCreating = false
                                errorMessage = err.message ?: "Failed to create Blend room"
                            }
                        )
                    }
                }
            )
        }
    }
}

@Composable
fun JoinBlendDialog(
    onDismiss: () -> Unit,
    onBlendJoined: (Playlist) -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current
    val coroutineScope = rememberCoroutineScope()

    val savedServerUrl by rememberPreference(blendServerUrlKey, BlendApiClient.DEFAULT_SERVER_URL)
    var linkOrCode by remember { mutableStateOf("") }
    var hostSource by remember { mutableStateOf<HostSourceOption>(HostSourceOption.Favorites) }
    var showSourcePicker by remember { mutableStateOf(false) }
    var isJoining by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    if (showSourcePicker) {
        HostSourcePickerDialog(
            currentSourceType = hostSource.sourceType(),
            currentPlaylistId = hostSource.playlistId(),
            onDismiss = { showSourcePicker = false },
            onSelect = { hostSource = it }
        )
    }

    DefaultDialog(
        onDismiss = { if (!isJoining) onDismiss() },
        horizontalAlignment = Alignment.Start
    ) {
        BasicText(
            text = "Join / Import Blend",
            style = typography.s.semiBold
        )

        Spacer(modifier = Modifier.height(12.dp))

        BasicText(
            text = "Blend link or room code",
            style = typography.xxs.secondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        BasicTextField(
            value = linkOrCode,
            onValueChange = {
                linkOrCode = it
                errorMessage = null
            },
            singleLine = true,
            textStyle = typography.xs.medium,
            cursorBrush = SolidColor(colorPalette.text),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorPalette.background2, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (linkOrCode.isEmpty()) {
                        BasicText(
                            text = "${BlendApiClient.DEFAULT_SERVER_URL}/b/abc12345",
                            style = typography.xs.secondary
                        )
                    }
                    inner()
                }
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        BasicText(
            text = "Your playlist (1st in blend)",
            style = typography.xxs.secondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .background(colorPalette.background2, RoundedCornerShape(8.dp))
                .clickable(enabled = !isJoining) { showSourcePicker = true }
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            BasicText(
                text = hostSource.label(),
                style = typography.xs.medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            BasicText(
                text = "Change",
                style = typography.xxs.semiBold.copy(color = colorPalette.accent)
            )
        }

        errorMessage?.let { err ->
            Spacer(modifier = Modifier.height(10.dp))
            BasicText(
                text = err,
                style = typography.xxs.copy(color = colorPalette.red)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            DialogTextButton(
                text = "Cancel",
                enabled = !isJoining,
                onClick = onDismiss
            )

            DialogTextButton(
                text = if (isJoining) "Joining..." else "Import",
                primary = true,
                enabled = !isJoining && linkOrCode.trim().isNotEmpty(),
                onClick = {
                    val parsed = BlendApiClient.parseBlendInput(
                        linkOrCode,
                        savedServerUrl.ifBlank { BlendApiClient.DEFAULT_SERVER_URL }
                    )
                    if (parsed == null) {
                        errorMessage = "Paste a full Blend link (https://.../b/code) or configure Blend server URL in Settings."
                        return@DialogTextButton
                    }

                    val (serverUrl, code) = parsed
                    isJoining = true
                    errorMessage = null

                    coroutineScope.launch {
                        val existing = withContext(Dispatchers.IO) {
                            Database.blendRoomByCode(code)?.let { room ->
                                Database.playlistOnce(room.playlistId)
                            }
                        }
                        if (existing != null) {
                            isJoining = false
                            onDismiss()
                            onBlendJoined(existing)
                            return@launch
                        }

                        val fetched = BlendApiClient.fetchRoom(serverUrl, code, refresh = false)
                        fetched.fold(
                            onSuccess = { remote ->
                                val playlist = withContext(Dispatchers.IO) {
                                    val newId = Database.insert(Playlist(name = remote.name))
                                    Database.upsert(
                                        BlendRoom(
                                            playlistId = newId,
                                            serverUrl = serverUrl,
                                            roomCode = remote.code,
                                            hostSecret = null,
                                            hostSourceType = hostSource.sourceType(),
                                            hostSourcePlaylistId = hostSource.playlistId()
                                        )
                                    )
                                    Playlist(id = newId, name = remote.name)
                                }
                                BlendSyncManager.syncBlend(playlist.id)
                                isJoining = false
                                onDismiss()
                                onBlendJoined(playlist)
                            },
                            onFailure = { err ->
                                isJoining = false
                                errorMessage = err.message ?: "Could not find Blend room"
                            }
                        )
                    }
                }
            )
        }
    }
}

@Composable
fun BlendCreatedShareDialog(
    blendName: String,
    shareUrl: String,
    onDismiss: () -> Unit,
    onOpenBlend: () -> Unit
) {
    val context = LocalContext.current
    val (colorPalette, typography) = LocalAppearance.current

    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start
    ) {
        BasicText(
            text = "Blend link ready",
            style = typography.s.semiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        BasicText(
            text = "Send this link to friends so they can add their Spotify or YouTube Music playlists. Tap Sync anytime inside \"$blendName\" to pull new playlists.",
            style = typography.xxs.secondary
        )
        Spacer(modifier = Modifier.height(12.dp))
        BasicText(
            text = shareUrl,
            style = typography.xxs.medium,
            modifier = Modifier
                .fillMaxWidth()
                .background(colorPalette.background2, RoundedCornerShape(8.dp))
                .clickable { copyBlendLink(context, shareUrl) }
                .padding(12.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth()
        ) {
            DialogTextButton(
                text = "Copy",
                onClick = { copyBlendLink(context, shareUrl) }
            )
            DialogTextButton(
                text = "Share",
                primary = true,
                onClick = {
                    shareBlendLink(context, blendName, shareUrl)
                    onDismiss()
                    onOpenBlend()
                }
            )
        }
    }
}
