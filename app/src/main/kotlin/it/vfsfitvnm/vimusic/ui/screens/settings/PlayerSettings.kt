package it.vfsfitvnm.vimusic.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import it.vfsfitvnm.innertube.models.AudioCodec
import it.vfsfitvnm.innertube.models.AudioQuality
import it.vfsfitvnm.vimusic.LocalPlayerAwareWindowInsets
import it.vfsfitvnm.vimusic.LocalPlayerServiceBinder
import it.vfsfitvnm.vimusic.enums.LiveUpdateIconStyle
import it.vfsfitvnm.vimusic.enums.LiveUpdatePillStyle
import it.vfsfitvnm.vimusic.service.LiveUpdateHelper
import it.vfsfitvnm.vimusic.ui.components.themed.Header
import it.vfsfitvnm.vimusic.ui.styling.LocalAppearance
import it.vfsfitvnm.vimusic.utils.audioCodecKey
import it.vfsfitvnm.vimusic.utils.audioQualityKey
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid16
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid6
import it.vfsfitvnm.vimusic.utils.liveUpdateIconStyleKey
import it.vfsfitvnm.vimusic.utils.liveUpdatePillStyleKey
import it.vfsfitvnm.vimusic.utils.liveUpdatesEnabledKey
import it.vfsfitvnm.vimusic.utils.liveUpdatesHideMediaNotificationKey
import it.vfsfitvnm.vimusic.utils.persistentQueueKey
import it.vfsfitvnm.vimusic.utils.rememberPreference
import it.vfsfitvnm.vimusic.utils.resumePlaybackWhenDeviceConnectedKey
import it.vfsfitvnm.vimusic.utils.skipSilenceKey
import it.vfsfitvnm.vimusic.utils.toast
import it.vfsfitvnm.vimusic.utils.volumeNormalizationKey

@ExperimentalAnimationApi
@Composable
fun PlayerSettings() {
    val context = LocalContext.current
    val (colorPalette) = LocalAppearance.current
    val binder = LocalPlayerServiceBinder.current

    var persistentQueue by rememberPreference(persistentQueueKey, false)
    var resumePlaybackWhenDeviceConnected by rememberPreference(
        resumePlaybackWhenDeviceConnectedKey,
        false
    )
    var audioQuality by rememberPreference(audioQualityKey, AudioQuality.Highest)
    var audioCodec by rememberPreference(audioCodecKey, AudioCodec.Auto)
    var skipSilence by rememberPreference(skipSilenceKey, false)
    var volumeNormalization by rememberPreference(volumeNormalizationKey, false)
    var liveUpdatesEnabled by rememberPreference(liveUpdatesEnabledKey, true)
    var liveUpdatesHideMediaNotification by rememberPreference(
        liveUpdatesHideMediaNotificationKey,
        false
    )
    var liveUpdatePillStyle by rememberPreference(
        liveUpdatePillStyleKey,
        LiveUpdatePillStyle.Waveform
    )
    var liveUpdateIconStyle by rememberPreference(
        liveUpdateIconStyleKey,
        LiveUpdateIconStyle.Thumbnail
    )
    var canPostLiveUpdates by remember {
        mutableStateOf(LiveUpdateHelper.canPostPromotedNotifications(context))
    }

    val activityResultLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    val liveUpdatesSettingsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            canPostLiveUpdates = LiveUpdateHelper.canPostPromotedNotifications(context)
            binder?.refreshLiveUpdate()
        }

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
        Header(title = "Player & Audio")

        SettingsEntryGroupText(title = "PLAYER")

        SwitchSettingEntry(
            title = "Persistent queue",
            text = "Save and restore playing songs",
            isChecked = persistentQueue,
            onCheckedChange = {
                persistentQueue = it
            }
        )

        if (isAtLeastAndroid6) {
            SwitchSettingEntry(
                title = "Resume playback",
                text = "When a wired or bluetooth device is connected",
                isChecked = resumePlaybackWhenDeviceConnected,
                onCheckedChange = {
                    resumePlaybackWhenDeviceConnected = it
                }
            )
        }

        if (isAtLeastAndroid16) {
            SettingsGroupSpacer()

            SettingsEntryGroupText(title = "LIVE UPDATES")

            SwitchSettingEntry(
                title = "Status bar Live Updates",
                text = "Show a live playback pill in the Android 16+ status bar",
                isChecked = liveUpdatesEnabled,
                onCheckedChange = {
                    liveUpdatesEnabled = it
                }
            )

            SwitchSettingEntry(
                title = "Hide default media notification",
                text = "Show only the Live Update notification with playback controls (hides Quick Settings media player)",
                isChecked = liveUpdatesHideMediaNotification,
                isEnabled = liveUpdatesEnabled,
                onCheckedChange = {
                    liveUpdatesHideMediaNotification = it
                }
            )

            EnumValueSelectorSettingsEntry(
                title = "Status bar pill icon",
                selectedValue = liveUpdateIconStyle,
                isEnabled = liveUpdatesEnabled,
                onValueSelected = { liveUpdateIconStyle = it },
                valueText = {
                    when (it) {
                        LiveUpdateIconStyle.Thumbnail -> "Song thumbnail"
                        LiveUpdateIconStyle.MusicNote -> "Music notes"
                        LiveUpdateIconStyle.Equalizer -> "Animated equalizer"
                        LiveUpdateIconStyle.ProgressRing -> "Progress ring"
                        LiveUpdateIconStyle.AppLogo -> "ViMusic logo"
                    }
                }
            )

            EnumValueSelectorSettingsEntry(
                title = "Status bar pill text",
                selectedValue = liveUpdatePillStyle,
                isEnabled = liveUpdatesEnabled,
                onValueSelected = { liveUpdatePillStyle = it },
                valueText = {
                    when (it) {
                        LiveUpdatePillStyle.Waveform -> "Animated waveform (·ılıl·)"
                        LiveUpdatePillStyle.TitleTicker -> "Scrolling song title"
                        LiveUpdatePillStyle.ProgressPercent -> "Track progress (%)"
                        LiveUpdatePillStyle.Title -> "Short song title"
                        LiveUpdatePillStyle.RemainingTime -> "Live countdown (2:45)"
                        LiveUpdatePillStyle.ElapsedTime -> "Elapsed time (1:24)"
                        LiveUpdatePillStyle.IconOnly -> "Icon only"
                    }
                }
            )

            SettingsEntry(
                title = "System Live Updates permission",
                text = if (canPostLiveUpdates) {
                    "Allowed in system settings"
                } else {
                    "Tap to allow Live Updates in system settings"
                },
                onClick = {
                    try {
                        liveUpdatesSettingsLauncher.launch(
                            LiveUpdateHelper.createPromotionSettingsIntent(context)
                        )
                    } catch (_: ActivityNotFoundException) {
                        try {
                            liveUpdatesSettingsLauncher.launch(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                            )
                        } catch (_: ActivityNotFoundException) {
                            context.toast("Couldn't open Live Updates notification settings")
                        }
                    }
                }
            )

            SettingsDescription(
                text = "Shows a compact live pill in the status bar when you leave ViMusic. Android hides an app's own status bar pill while that app is open on screen."
            )
        }

        SettingsGroupSpacer()

        SettingsEntryGroupText(title = "AUDIO")

        EnumValueSelectorSettingsEntry(
            title = "Audio quality",
            selectedValue = audioQuality,
            onValueSelected = { audioQuality = it },
            valueText = {
                when (it) {
                    AudioQuality.Highest -> "Highest (best available)"
                    AudioQuality.Medium -> "Medium (balanced)"
                    AudioQuality.Low -> "Low (data saver)"
                }
            }
        )

        EnumValueSelectorSettingsEntry(
            title = "Preferred codec",
            selectedValue = audioCodec,
            onValueSelected = { audioCodec = it },
            valueText = {
                when (it) {
                    AudioCodec.Auto -> "Auto (Opus 48 kHz preferred)"
                    AudioCodec.Opus -> "Opus"
                    AudioCodec.AAC -> "AAC"
                }
            }
        )

        SettingsDescription(
            text = "Applies to uncached songs. Clear cached audio to re-fetch already cached tracks at the new quality."
        )

        SwitchSettingEntry(
            title = "Skip silence",
            text = "Skip silent parts during playback",
            isChecked = skipSilence,
            onCheckedChange = {
                skipSilence = it
            }
        )

        SwitchSettingEntry(
            title = "Loudness normalization",
            text = "Normalize volume to -14 LUFS without dynamic compression",
            isChecked = volumeNormalization,
            onCheckedChange = {
                volumeNormalization = it
            }
        )

        SettingsEntry(
            title = "Equalizer",
            text = "Interact with the system equalizer",
            onClick = {
                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, binder?.player?.audioSessionId)
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                }

                try {
                    activityResultLauncher.launch(intent)
                } catch (e: ActivityNotFoundException) {
                    context.toast("Couldn't find an application to equalize audio")
                }
            }
        )
    }
}
