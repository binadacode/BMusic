package it.vfsfitvnm.vimusic.ui.screens.settings

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SnapshotMutationPolicy
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.LocalPlayerAwareWindowInsets
import it.vfsfitvnm.vimusic.blend.BlendApiClient
import it.vfsfitvnm.vimusic.blend.BlendHostAvatarCatalog
import it.vfsfitvnm.vimusic.blend.BlendHostAvatarStore
import it.vfsfitvnm.vimusic.car.AutoDanceFloorRuntime
import it.vfsfitvnm.vimusic.car.contract.AnimatedDanceFloorRenderer
import it.vfsfitvnm.vimusic.query
import it.vfsfitvnm.vimusic.service.PlayerMediaBrowserService
import it.vfsfitvnm.vimusic.ui.components.themed.Header
import it.vfsfitvnm.vimusic.ui.components.themed.HostAvatarCanvas
import it.vfsfitvnm.vimusic.ui.components.themed.HostAvatarCustomizerDialog
import it.vfsfitvnm.vimusic.ui.components.themed.TextFieldDialog
import it.vfsfitvnm.vimusic.ui.styling.LocalAppearance
import it.vfsfitvnm.vimusic.utils.autoDanceFloorArtworkKey
import it.vfsfitvnm.vimusic.utils.blendHostAvatarKey
import it.vfsfitvnm.vimusic.utils.blendHostNameKey
import it.vfsfitvnm.vimusic.utils.blendServerUrlKey
import it.vfsfitvnm.vimusic.utils.preferences
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid12
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid6
import it.vfsfitvnm.vimusic.utils.isIgnoringBatteryOptimizations
import it.vfsfitvnm.vimusic.utils.isInvincibilityEnabledKey
import it.vfsfitvnm.vimusic.utils.pauseSearchHistoryKey
import it.vfsfitvnm.vimusic.utils.rememberPreference
import it.vfsfitvnm.vimusic.utils.toast
import kotlinx.coroutines.flow.distinctUntilChanged

@SuppressLint("BatteryLife")
@ExperimentalAnimationApi
@Composable
fun OtherSettings() {
    val context = LocalContext.current
    val (colorPalette) = LocalAppearance.current

    var isAndroidAutoEnabled by remember {
        val component = ComponentName(context, PlayerMediaBrowserService::class.java)
        val disabledFlag = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val enabledFlag = PackageManager.COMPONENT_ENABLED_STATE_ENABLED

        mutableStateOf(
            value = context.packageManager.getComponentEnabledSetting(component) != disabledFlag,
            policy = object : SnapshotMutationPolicy<Boolean> {
                override fun equivalent(a: Boolean, b: Boolean): Boolean {
                    context.packageManager.setComponentEnabledSetting(
                        component,
                        if (b) enabledFlag else disabledFlag,
                        PackageManager.DONT_KILL_APP
                    )
                    return a == b
                }
            }
        )
    }

    var isCarDanceFloorEnabled by remember {
        mutableStateOf(
            value = AutoDanceFloorRuntime.isCarAppEnabled(context),
            policy = object : SnapshotMutationPolicy<Boolean> {
                override fun equivalent(a: Boolean, b: Boolean): Boolean {
                    AutoDanceFloorRuntime.setCarAppEnabled(context, b)
                    return a == b
                }
            }
        )
    }

    var isInvincibilityEnabled by rememberPreference(isInvincibilityEnabledKey, false)
    var isAutoDanceFloorArtworkEnabled by rememberPreference(autoDanceFloorArtworkKey, false)

    var isIgnoringBatteryOptimizations by remember {
        mutableStateOf(context.isIgnoringBatteryOptimizations)
    }

    val activityResultLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            isIgnoringBatteryOptimizations = context.isIgnoringBatteryOptimizations
        }

    var pauseSearchHistory by rememberPreference(pauseSearchHistoryKey, false)
    var blendServerUrl by rememberPreference(blendServerUrlKey, BlendApiClient.DEFAULT_SERVER_URL)
    var blendHostName by rememberPreference(blendHostNameKey, "Host")
    var blendHostAvatarRaw by rememberPreference(blendHostAvatarKey, "")

    var isEditingBlendServer by remember { mutableStateOf(false) }
    var isEditingBlendHostName by remember { mutableStateOf(false) }
    var isCustomizingHostAvatar by remember { mutableStateOf(false) }

    if (isEditingBlendServer) {
        TextFieldDialog(
            hintText = BlendApiClient.DEFAULT_SERVER_URL,
            initialTextInput = blendServerUrl.ifBlank { BlendApiClient.DEFAULT_SERVER_URL },
            onDismiss = { isEditingBlendServer = false },
            isTextInputValid = { true },
            onDone = { text ->
                blendServerUrl = BlendApiClient.normalizeServerUrl(text).ifEmpty {
                    BlendApiClient.DEFAULT_SERVER_URL
                }
            }
        )
    }

    if (isEditingBlendHostName) {
        TextFieldDialog(
            hintText = "Your display name",
            initialTextInput = blendHostName,
            onDismiss = { isEditingBlendHostName = false },
            onDone = { text ->
                blendHostName = text.trim().ifEmpty { "Host" }
            }
        )
    }

    if (isCustomizingHostAvatar) {
        HostAvatarCustomizerDialog(
            onDismiss = { isCustomizingHostAvatar = false },
            onSaved = {
                blendHostName = context.preferences.getString(blendHostNameKey, "Host")?.trim().orEmpty().ifEmpty { "Host" }
                blendHostAvatarRaw = context.preferences.getString(blendHostAvatarKey, "").orEmpty()
            }
        )
    }

    val queriesCount by remember {
        Database.queriesCount().distinctUntilChanged()
    }.collectAsState(initial = 0)

    Column(
        modifier = Modifier
            .background(colorPalette.background0)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Vertical + WindowInsetsSides.End)
                    .asPaddingValues()
            )
    ) {
        Header(title = "Other")

        SettingsEntryGroupText(title = "ANDROID AUTO")

        SettingsDescription(text = "Remember to enable \"Unknown sources\" in the Developer Settings of Android Auto.")

        SwitchSettingEntry(
            title = "Android Auto",
            text = "Show ViMusic as a media app and split-screen card alongside Google Maps",
            isChecked = isAndroidAutoEnabled,
            onCheckedChange = { isAndroidAutoEnabled = it }
        )

        SwitchSettingEntry(
            title = "Dance Floor in Media Card",
            text = "Replace album art with animated 3D Dance Floor in Android Auto (off = normal song artwork)",
            isChecked = isAutoDanceFloorArtworkEnabled,
            onCheckedChange = { isAutoDanceFloorArtworkEnabled = it }
        )

        if (AutoDanceFloorRuntime.isCarAppToggleable) {
            SwitchSettingEntry(
                title = "3D Dance Floor Car App",
                text = "Fullscreen 3D stage in Navigation slot (replaces split-screen media card alongside Maps while enabled; reconnect Android Auto after changing)",
                isChecked = isCarDanceFloorEnabled,
                onCheckedChange = { isCarDanceFloorEnabled = it }
            )
        } else {
            SettingsDescription(
                text = "Android Auto Dance Floor mode: ${AutoDanceFloorRuntime.mode.displayName}"
            )
        }

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "SEARCH HISTORY")

        SwitchSettingEntry(
            title = "Pause search history",
            text = "Neither save new searched queries nor show history",
            isChecked = pauseSearchHistory,
            onCheckedChange = { pauseSearchHistory = it }
        )

        SettingsEntry(
            title = "Clear search history",
            text = if (queriesCount > 0) {
                "Delete $queriesCount search queries"
            } else {
                "History is empty"
            },
            isEnabled = queriesCount > 0,
            onClick = { query(Database::clearQueries) }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "SERVICE LIFETIME")

        ImportantSettingsDescription(text = "If battery optimizations are applied, the playback notification can suddenly disappear when paused.")

        if (isAtLeastAndroid12) {
            SettingsDescription(text = "Since Android 12, disabling battery optimizations is required for the \"Invincible service\" option to take effect.")
        }

        SettingsEntry(
            title = "Ignore battery optimizations",
            isEnabled = !isIgnoringBatteryOptimizations,
            text = if (isIgnoringBatteryOptimizations) {
                "Already unrestricted"
            } else {
                "Disable background restrictions"
            },
            onClick = {
                if (!isAtLeastAndroid6) return@SettingsEntry

                try {
                    activityResultLauncher.launch(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                    )
                } catch (e: ActivityNotFoundException) {
                    try {
                        activityResultLauncher.launch(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        )
                    } catch (e: ActivityNotFoundException) {
                        context.toast("Couldn't find battery optimization settings, please whitelist ViMusic manually")
                    }
                }
            }
        )

        SwitchSettingEntry(
            title = "Invincible service",
            text = "When turning off battery optimizations is not enough",
            isChecked = isInvincibilityEnabled,
            onCheckedChange = { isInvincibilityEnabled = it }
        )

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "BLEND")

        SettingsDescription(text = "Configure your hosted ViMusic Blend web companion so friends can add Spotify and YouTube Music playlists via a web link.")

        SettingsEntry(
            title = "Blend server URL",
            text = blendServerUrl.ifBlank { BlendApiClient.DEFAULT_SERVER_URL },
            onClick = { isEditingBlendServer = true }
        )

        SettingsEntry(
            title = "Your display name",
            text = blendHostName.ifBlank { "Host" },
            onClick = { isEditingBlendHostName = true }
        )

        val customHostAvatar = remember(blendHostAvatarRaw) {
            BlendHostAvatarStore.deserialize(blendHostAvatarRaw)
        }
        val previewHostAvatar = remember(customHostAvatar, blendHostName) {
            customHostAvatar ?: AnimatedDanceFloorRenderer.createDeterministicAvatar(
                blendHostName.ifBlank { "Host" },
                0
            )
        }

        SettingsEntry(
            title = "Your host avatar",
            text = if (customHostAvatar != null) {
                "Custom • ${BlendHostAvatarCatalog.danceLabel(customHostAvatar.danceStyle)}"
            } else {
                "Default • Tap to customize 3D character"
            },
            onClick = { isCustomizingHostAvatar = true },
            trailingContent = {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFF6F1E9))
                        .border(1.dp, Color(0xFFDDD5C9), RoundedCornerShape(10.dp))
                        .padding(2.dp)
                ) {
                    HostAvatarCanvas(
                        avatar = previewHostAvatar,
                        animate = false,
                        showPedestal = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        )
    }
}
