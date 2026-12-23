package it.vfsfitvnm.vimusic.ui.components.themed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import it.vfsfitvnm.vimusic.blend.AvatarChoiceOption
import it.vfsfitvnm.vimusic.blend.AvatarColorOption
import it.vfsfitvnm.vimusic.blend.BlendApiClient
import it.vfsfitvnm.vimusic.blend.BlendHostAvatarCatalog
import it.vfsfitvnm.vimusic.blend.BlendHostAvatarStore
import it.vfsfitvnm.vimusic.car.contract.AnimatedDanceFloorRenderer
import it.vfsfitvnm.vimusic.car.contract.AutoAvatarConfig
import it.vfsfitvnm.vimusic.models.BlendRoom
import it.vfsfitvnm.vimusic.ui.styling.LocalAppearance
import it.vfsfitvnm.vimusic.utils.blendHostNameKey
import it.vfsfitvnm.vimusic.utils.medium
import it.vfsfitvnm.vimusic.utils.preferences
import it.vfsfitvnm.vimusic.utils.secondary
import it.vfsfitvnm.vimusic.utils.semiBold
import it.vfsfitvnm.vimusic.utils.toast
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private enum class AvatarStudioTab(val label: String) {
    HEAD("Head"),
    HAIR("Hair"),
    FACE("Face"),
    TORSO("Torso"),
    ARMS("Arms"),
    LEGS("Legs"),
    SHOES("Shoes"),
    STAGE("Stage")
}

@Composable
fun HostAvatarCanvas(
    avatar: AutoAvatarConfig,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    showPedestal: Boolean = true
) {
    var timeSec by remember { mutableStateOf(0f) }

    if (animate) {
        LaunchedEffect(Unit) {
            val startNanos = withFrameNanos { it }
            while (isActive) {
                withFrameNanos { frameNanos ->
                    timeSec = ((frameNanos - startNanos) / 1_000_000_000f)
                }
            }
        }
    }

    Canvas(modifier = modifier) {
        drawIntoCanvas { canvas ->
            AnimatedDanceFloorRenderer.drawAvatarPreview(
                canvas = canvas.nativeCanvas,
                width = size.width,
                height = size.height,
                avatar = avatar,
                timeSec = if (animate) timeSec else 0f,
                isPlaying = animate,
                showPedestal = showPedestal
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HostAvatarCustomizerDialog(
    onDismiss: () -> Unit,
    syncRoom: BlendRoom? = null,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val (colorPalette, typography) = LocalAppearance.current
    val coroutineScope = rememberCoroutineScope()

    val initialHostName = remember {
        context.preferences.getString(blendHostNameKey, "Host")?.trim().orEmpty().ifEmpty { "Host" }
    }
    val initialCustom = remember {
        BlendHostAvatarStore.loadCustomHostAvatar(context.preferences)
    }

    var hostNameDraft by remember { mutableStateOf(initialHostName) }
    var draft by remember {
        mutableStateOf(
            initialCustom ?: AnimatedDanceFloorRenderer.createDeterministicAvatar(initialHostName, 0)
        )
    }
    var useDefaultOnSave by remember { mutableStateOf(initialCustom == null) }
    var activeTab by remember { mutableStateOf(AvatarStudioTab.HEAD) }
    var isSaving by remember { mutableStateOf(false) }

    fun updateDraft(transform: AutoAvatarConfig.() -> AutoAvatarConfig) {
        draft = draft.transform()
        useDefaultOnSave = false
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colorPalette.background1)
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Customize Host Avatar",
                        style = typography.s.semiBold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    BasicText(
                        text = "Dances on Android Auto & syncs to Live Blend",
                        style = typography.xxs.secondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Warm parchment 3D stage preview card
            val stageBg = Color(0xFFF6F1E9)
            val stageBorder = Color(0xFFDDD5C9)
            val stageInk = Color(0xFF1C1C19)
            val stageAccent = Color(0xFFC84B31)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(stageBg)
                    .border(1.5.dp, stageBorder, RoundedCornerShape(14.dp))
                    .padding(10.dp)
            ) {
                // Live 60fps dancing clay avatar
                HostAvatarCanvas(
                    avatar = draft,
                    animate = true,
                    showPedestal = true,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 12.dp, bottom = 18.dp)
                )

                // Top overlay controls: Dance style cycler + Randomize
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFFEDE6DC))
                            .border(1.dp, Color(0xFFD5CCC0), RoundedCornerShape(999.dp))
                            .clickable(enabled = !isSaving) {
                                val list = BlendHostAvatarCatalog.danceStyles
                                val idx = list.indexOfFirst { it.id == draft.danceStyle }.coerceAtLeast(0)
                                val next = list[(idx + 1) % list.size]
                                updateDraft { copy(danceStyle = next.id) }
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        BasicText(
                            text = BlendHostAvatarCatalog.danceLabel(draft.danceStyle),
                            style = typography.xxs.semiBold.copy(color = stageAccent)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFFEDE6DC))
                            .border(1.dp, Color(0xFFD5CCC0), RoundedCornerShape(999.dp))
                            .clickable(enabled = !isSaving) {
                                draft = AnimatedDanceFloorRenderer.createRandomAvatar()
                                useDefaultOnSave = false
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        BasicText(
                            text = "Randomize",
                            style = typography.xxs.semiBold.copy(color = stageInk)
                        )
                    }
                }

                // Bottom nameplate
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFFEAE3D8))
                        .padding(horizontal = 12.dp, vertical = 3.dp)
                ) {
                    BasicText(
                        text = hostNameDraft.trim().ifEmpty { "Host" }.take(16),
                        style = typography.xxs.semiBold.copy(color = stageInk),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 8-Part Selector Grid (2 rows of 4)
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AvatarStudioTab.values().toList().chunked(4).forEach { rowTabs ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        rowTabs.forEach { tab ->
                            val selected = tab == activeTab
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) colorPalette.accent else colorPalette.background2)
                                    .clickable(enabled = !isSaving) { activeTab = tab }
                                    .padding(vertical = 7.dp)
                            ) {
                                BasicText(
                                    text = tab.label,
                                    style = typography.xxs.semiBold.copy(
                                        color = if (selected) colorPalette.onAccent else colorPalette.text
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Active Part Controls (scrollable)
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 2.dp)
            ) {
                when (activeTab) {
                    AvatarStudioTab.HEAD -> {
                        AvatarChoiceGrid(
                            title = "Head Shape",
                            options = BlendHostAvatarCatalog.headShapes,
                            selectedId = draft.headShape,
                            columns = 4,
                            onSelect = { id -> updateDraft { copy(headShape = id) } }
                        )
                        AvatarSwatchRow(
                            title = "Skin Tone",
                            options = BlendHostAvatarCatalog.skinTones,
                            selectedId = draft.skin,
                            onSelect = { id -> updateDraft { copy(skin = id) } }
                        )
                        AvatarChoiceGrid(
                            title = "Ear Accessories",
                            options = BlendHostAvatarCatalog.earStyles,
                            selectedId = draft.ears,
                            columns = 3,
                            onSelect = { id -> updateDraft { copy(ears = id) } }
                        )
                    }

                    AvatarStudioTab.HAIR -> {
                        AvatarChoiceGrid(
                            title = "Hair & Headwear",
                            options = BlendHostAvatarCatalog.hairStyles,
                            selectedId = draft.hairStyle,
                            columns = 4,
                            onSelect = { id -> updateDraft { copy(hairStyle = id) } }
                        )
                        AvatarSwatchRow(
                            title = "Hair / Hat Color",
                            options = BlendHostAvatarCatalog.hairColors,
                            selectedId = draft.hairColor,
                            onSelect = { id -> updateDraft { copy(hairColor = id) } }
                        )
                    }

                    AvatarStudioTab.FACE -> {
                        AvatarChoiceGrid(
                            title = "Eyes & Eyewear",
                            options = BlendHostAvatarCatalog.eyeStyles,
                            selectedId = draft.eyes,
                            columns = 3,
                            onSelect = { id -> updateDraft { copy(eyes = id) } }
                        )
                        AvatarChoiceGrid(
                            title = "Mouth & Facial Hair",
                            options = BlendHostAvatarCatalog.mouthStyles,
                            selectedId = draft.mouth,
                            columns = 3,
                            onSelect = { id -> updateDraft { copy(mouth = id) } }
                        )
                    }

                    AvatarStudioTab.TORSO -> {
                        AvatarChoiceGrid(
                            title = "Top Style",
                            options = BlendHostAvatarCatalog.topStyles,
                            selectedId = draft.topStyle,
                            columns = 4,
                            onSelect = { id -> updateDraft { copy(topStyle = id) } }
                        )
                        AvatarSwatchRow(
                            title = "Top Color",
                            options = BlendHostAvatarCatalog.topColors,
                            selectedId = draft.topColor,
                            onSelect = { id -> updateDraft { copy(topColor = id) } }
                        )
                    }

                    AvatarStudioTab.ARMS -> {
                        AvatarChoiceGrid(
                            title = "Sleeve Length",
                            options = BlendHostAvatarCatalog.sleeveStyles,
                            selectedId = draft.sleeve,
                            columns = 3,
                            onSelect = { id -> updateDraft { copy(sleeve = id) } }
                        )
                        AvatarChoiceGrid(
                            title = "Arm Pose",
                            options = BlendHostAvatarCatalog.armPoses,
                            selectedId = draft.armPose,
                            columns = 4,
                            onSelect = { id -> updateDraft { copy(armPose = id) } }
                        )
                    }

                    AvatarStudioTab.LEGS -> {
                        AvatarChoiceGrid(
                            title = "Pants Style",
                            options = BlendHostAvatarCatalog.pantsStyles,
                            selectedId = draft.pantsStyle,
                            columns = 4,
                            onSelect = { id -> updateDraft { copy(pantsStyle = id) } }
                        )
                        AvatarSwatchRow(
                            title = "Pants Color",
                            options = BlendHostAvatarCatalog.pantsColors,
                            selectedId = draft.pantsColor,
                            onSelect = { id -> updateDraft { copy(pantsColor = id) } }
                        )
                    }

                    AvatarStudioTab.SHOES -> {
                        AvatarChoiceGrid(
                            title = "Footwear Style",
                            options = BlendHostAvatarCatalog.shoeStyles,
                            selectedId = draft.shoeStyle,
                            columns = 4,
                            onSelect = { id -> updateDraft { copy(shoeStyle = id) } }
                        )
                        AvatarSwatchRow(
                            title = "Shoe Color",
                            options = BlendHostAvatarCatalog.shoeColors,
                            selectedId = draft.shoeColor,
                            onSelect = { id -> updateDraft { copy(shoeColor = id) } }
                        )
                    }

                    AvatarStudioTab.STAGE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            BasicText(
                                text = "Host Display Name",
                                style = typography.xxs.secondary
                            )
                            BasicTextField(
                                value = hostNameDraft,
                                onValueChange = { next ->
                                    hostNameDraft = next.take(24)
                                    if (useDefaultOnSave) {
                                        val clean = hostNameDraft.trim().ifEmpty { "Host" }
                                        draft = AnimatedDanceFloorRenderer.createDeterministicAvatar(clean, 0)
                                    }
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
                                        if (hostNameDraft.isEmpty()) {
                                            BasicText(
                                                text = "Host",
                                                style = typography.xs.secondary
                                            )
                                        }
                                        inner()
                                    }
                                }
                            )
                        }

                        AvatarChoiceGrid(
                            title = "Dance Style",
                            options = BlendHostAvatarCatalog.danceStyles,
                            selectedId = draft.danceStyle,
                            columns = 3,
                            onSelect = { id -> updateDraft { copy(danceStyle = id) } }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Footer actions
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                DialogTextButton(
                    text = "Reset",
                    enabled = !isSaving,
                    onClick = {
                        val cleanName = hostNameDraft.trim().ifEmpty { "Host" }
                        draft = AnimatedDanceFloorRenderer.createDeterministicAvatar(cleanName, 0)
                        useDefaultOnSave = true
                    }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DialogTextButton(
                        text = "Cancel",
                        enabled = !isSaving,
                        onClick = onDismiss
                    )

                    DialogTextButton(
                        text = if (isSaving) "Saving..." else "Save",
                        primary = true,
                        enabled = !isSaving,
                        onClick = {
                            val cleanName = hostNameDraft.trim().ifEmpty { "Host" }
                            isSaving = true
                            context.preferences.edit {
                                putString(blendHostNameKey, cleanName)
                            }
                            if (useDefaultOnSave) {
                                BlendHostAvatarStore.clearHostAvatar(context.preferences)
                            } else {
                                BlendHostAvatarStore.saveHostAvatar(context.preferences, draft)
                            }

                            val secret = syncRoom?.hostSecret?.takeIf { it.isNotBlank() }
                            if (syncRoom != null && secret != null) {
                                coroutineScope.launch {
                                    val dto = if (useDefaultOnSave) {
                                        null
                                    } else {
                                        BlendHostAvatarStore.toBlendAvatarDto(draft)
                                    }
                                    BlendApiClient.pushHostAvatar(
                                        serverUrl = syncRoom.serverUrl,
                                        code = syncRoom.roomCode,
                                        hostSecret = secret,
                                        hostName = cleanName,
                                        avatar = dto
                                    )
                                    isSaving = false
                                    context.toast(
                                        if (useDefaultOnSave) "Host avatar reset to default"
                                        else "Host avatar saved & synced!"
                                    )
                                    onSaved()
                                    onDismiss()
                                }
                            } else {
                                isSaving = false
                                context.toast(
                                    if (useDefaultOnSave) "Host avatar reset to default"
                                    else "Host avatar saved!"
                                )
                                onSaved()
                                onDismiss()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AvatarChoiceGrid(
    title: String,
    options: List<AvatarChoiceOption>,
    selectedId: String,
    columns: Int,
    onSelect: (String) -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(
            text = title,
            style = typography.xxs.secondary
        )

        options.chunked(columns).forEach { rowOptions ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowOptions.forEach { option ->
                    val isSelected = option.id == selectedId
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isSelected) colorPalette.accent.copy(alpha = 0.2f)
                                else colorPalette.background2
                            )
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) colorPalette.accent else Color.Transparent,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelect(option.id) }
                            .padding(horizontal = 6.dp, vertical = 9.dp)
                    ) {
                        BasicText(
                            text = option.label,
                            style = typography.xxs.medium.copy(
                                color = if (isSelected) colorPalette.accent else colorPalette.text,
                                textAlign = TextAlign.Center
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(columns - rowOptions.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AvatarSwatchRow(
    title: String,
    options: List<AvatarColorOption>,
    selectedId: String,
    onSelect: (String) -> Unit
) {
    val (colorPalette, typography) = LocalAppearance.current

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(
            text = title,
            style = typography.xxs.secondary
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            options.forEach { option ->
                val isSelected = option.id == selectedId
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(option.id) }
                        .padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) colorPalette.accent else colorPalette.textDisabled.copy(alpha = 0.4f),
                                shape = CircleShape
                            )
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color(option.hex), Color(option.shadowHex))
                                )
                            )
                    )
                    BasicText(
                        text = option.label,
                        style = typography.xxs.copy(
                            color = if (isSelected) colorPalette.accent else colorPalette.textSecondary,
                            textAlign = TextAlign.Center
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
