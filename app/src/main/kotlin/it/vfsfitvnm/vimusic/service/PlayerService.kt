package it.vfsfitvnm.vimusic.service

import android.os.Binder as AndroidBinder
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.database.SQLException
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.Icon
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.PowerManager
import android.text.format.DateUtils
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat.startForegroundService
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.core.text.isDigitsOnly
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink.DefaultAudioProcessorChain
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.audio.SonicAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import it.vfsfitvnm.innertube.Innertube
import it.vfsfitvnm.innertube.models.AudioCodec
import it.vfsfitvnm.innertube.models.AudioQuality
import it.vfsfitvnm.innertube.models.NavigationEndpoint
import it.vfsfitvnm.innertube.models.bodies.PlayerBody
import it.vfsfitvnm.innertube.models.bodies.SearchBody
import it.vfsfitvnm.innertube.requests.player
import it.vfsfitvnm.innertube.requests.searchPage
import it.vfsfitvnm.innertube.utils.from
import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.MainActivity
import it.vfsfitvnm.vimusic.R
import it.vfsfitvnm.vimusic.blend.BlendApiClient
import it.vfsfitvnm.vimusic.blend.BlendDanceFloorRenderer
import it.vfsfitvnm.vimusic.blend.BlendHostAvatarStore
import it.vfsfitvnm.vimusic.blend.BlendLiveStatusDto
import it.vfsfitvnm.vimusic.blend.BlendNowPlayingPayload
import it.vfsfitvnm.vimusic.blend.BlendPickerStore
import it.vfsfitvnm.vimusic.blend.BlendUpNextTrackDto
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorBridge
import it.vfsfitvnm.vimusic.car.contract.AutoDanceFloorState
import it.vfsfitvnm.vimusic.car.contract.AutoTransportController
import it.vfsfitvnm.vimusic.enums.ExoPlayerDiskCacheMaxSize
import it.vfsfitvnm.vimusic.enums.LiveUpdateIconStyle
import it.vfsfitvnm.vimusic.enums.LiveUpdatePillStyle
import it.vfsfitvnm.vimusic.models.BlendRoom
import it.vfsfitvnm.vimusic.models.Event
import it.vfsfitvnm.vimusic.models.QueuedMediaItem
import it.vfsfitvnm.vimusic.query
import it.vfsfitvnm.vimusic.utils.InvincibleService
import it.vfsfitvnm.vimusic.utils.TimerJob
import it.vfsfitvnm.vimusic.utils.YouTubeRadio
import it.vfsfitvnm.vimusic.utils.activityPendingIntent
import it.vfsfitvnm.vimusic.utils.asMediaItem
import it.vfsfitvnm.vimusic.utils.autoDanceFloorArtworkKey
import it.vfsfitvnm.vimusic.utils.blendHostAvatarKey
import it.vfsfitvnm.vimusic.utils.blendHostNameKey
import it.vfsfitvnm.vimusic.utils.broadCastPendingIntent
import it.vfsfitvnm.vimusic.utils.exoPlayerDiskCacheMaxSizeKey
import it.vfsfitvnm.vimusic.utils.findNextMediaItemById
import it.vfsfitvnm.vimusic.utils.forcePlayAtIndex
import it.vfsfitvnm.vimusic.utils.forcePlayFromBeginning
import it.vfsfitvnm.vimusic.utils.forceSeekToNext
import it.vfsfitvnm.vimusic.utils.forceSeekToPrevious
import it.vfsfitvnm.vimusic.utils.getEnum
import it.vfsfitvnm.vimusic.utils.intent
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid13
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid16
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid6
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid8
import it.vfsfitvnm.vimusic.utils.isInvincibilityEnabledKey
import it.vfsfitvnm.vimusic.utils.isShowingThumbnailInLockscreenKey
import it.vfsfitvnm.vimusic.utils.liveUpdateIconStyleKey
import it.vfsfitvnm.vimusic.utils.liveUpdatePillStyleKey
import it.vfsfitvnm.vimusic.utils.liveUpdatesEnabledKey
import it.vfsfitvnm.vimusic.utils.liveUpdatesHideMediaNotificationKey
import it.vfsfitvnm.vimusic.utils.mediaItems
import it.vfsfitvnm.vimusic.utils.persistentQueueKey
import it.vfsfitvnm.vimusic.utils.preferences
import it.vfsfitvnm.vimusic.utils.queueLoopEnabledKey
import it.vfsfitvnm.vimusic.utils.resumePlaybackWhenDeviceConnectedKey
import it.vfsfitvnm.vimusic.utils.shouldBePlaying
import it.vfsfitvnm.vimusic.utils.skipSilenceKey
import it.vfsfitvnm.vimusic.utils.timer
import it.vfsfitvnm.vimusic.utils.toast
import it.vfsfitvnm.vimusic.utils.trackLoopEnabledKey
import it.vfsfitvnm.vimusic.utils.audioCodecKey
import it.vfsfitvnm.vimusic.utils.audioQualityKey
import it.vfsfitvnm.vimusic.utils.volumeNormalizationKey
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

@Suppress("DEPRECATION")
class PlayerService : InvincibleService(), Player.Listener, PlaybackStatsListener.Callback,
    SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var mediaSession: MediaSession
    private lateinit var cache: SimpleCache
    private lateinit var player: ExoPlayer

    private val supportedPlaybackActions: Long by lazy {
        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or
            PlaybackState.ACTION_PLAY_FROM_SEARCH
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            actions = actions or
                PlaybackState.ACTION_PREPARE or
                PlaybackState.ACTION_PREPARE_FROM_MEDIA_ID or
                PlaybackState.ACTION_PREPARE_FROM_SEARCH
        }
        actions
    }

    private var isMediaBrowserConnected = false
    private var isCarMediaClientConnected = false
    private var isAutoDanceFloorArtworkEnabled = false

    private var notificationManager: NotificationManager? = null

    private var timerJob: TimerJob? = null

    private var radio: YouTubeRadio? = null

    private lateinit var bitmapProvider: BitmapProvider

    private val coroutineScope = CoroutineScope(Dispatchers.IO) + Job()

    private var volumeNormalizationJob: Job? = null

    private var activeLiveBlendRoom: BlendRoom? = null
    private var activeLiveBlendRoomName: String? = null
    private val _activeLiveBlendPlaylistId = MutableStateFlow<Long?>(null)
    private val _liveBlendStatus = MutableStateFlow<BlendLiveStatusDto?>(null)
    private var blendLiveSyncJob: Job? = null
    private var blendLiveHeartbeatJob: Job? = null
    private var blendDanceFloorRenderJob: Job? = null
    private var danceFloorAnimationJob: Job? = null
    private var danceFloorAnimTimeSec: Float = 0f
    private var blendDanceFloorBitmap: Bitmap? = null
    private var lastBlendDanceFloorRenderKey: String? = null
    private var lastBlendSkippedTrackId: String? = null
    private var lastBlendPushAtMs: Long = 0L

    private var isPersistentQueueEnabled = false
    private var isShowingThumbnailInLockscreen = true
    override var isInvincibilityEnabled = false

    private var isLiveUpdatesEnabled = true
    private var isHidingDefaultMediaNotification = false
    private var liveUpdatePillStyle = LiveUpdatePillStyle.Waveform
    private var liveUpdateIconStyle = LiveUpdateIconStyle.Thumbnail
    private var liveUpdateAnimationStep = 0
    private var lastLiveUpdateMediaId: String? = null
    private var lastLiveUpdateProgressKey: Int? = null
    private var lastLiveUpdateIsPlaying: Boolean? = null
    private var hasLiveUpdatePlayedInSession = false
    private var isLiveUpdateDismissedWhilePaused = false
    private var liveUpdateArtworkUri: Uri? = null
    private var liveUpdateArtworkBitmap: Bitmap? = null
    private var liveUpdateRoundedArtwork: Bitmap? = null
    private var liveUpdateThumbnailIcon: Icon? = null
    private var liveUpdateArtworkJob: Job? = null
    private var powerManager: PowerManager? = null
    private var screenStateReceiver: BroadcastReceiver? = null

    private val liveUpdatePausedTimeoutRunnable = Runnable {
        if (!player.shouldBePlaying) {
            isLiveUpdateDismissedWhilePaused = true
            cancelLiveUpdateNotification()
        }
    }

    private val liveUpdateTickRunnable = object : Runnable {
        override fun run() {
            if (!player.isPlaying || !isScreenInteractive()) return
            val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
            val animates = LiveUpdateHelper.needsAnimationTick(
                liveUpdatePillStyle,
                liveUpdateIconStyle
            ) || (durationMs <= 0L && (
                liveUpdatePillStyle == LiveUpdatePillStyle.RemainingTime ||
                    liveUpdatePillStyle == LiveUpdatePillStyle.ProgressPercent
                ))
            if (animates) {
                liveUpdateAnimationStep++
                updateLiveUpdateNotification(force = true)
            } else {
                updateLiveUpdateNotification(force = false)
            }
        }
    }

    @Volatile
    private var audioQuality = AudioQuality.Highest

    @Volatile
    private var audioCodec = AudioCodec.Auto

    private var audioManager: AudioManager? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null

    private var loudnessEnhancer: LoudnessEnhancer? = null

    private val binder = Binder()

    private var isNotificationStarted = false
    private var foregroundNotificationId: Int? = null

    private val streamSources = LinkedHashMap<String, StreamSource>(4, 0.75f, true)
    private var lastAutoRecoveryMediaId: String? = null

    private fun getValidStreamSource(videoId: String): StreamSource? = synchronized(streamSources) {
        val source = streamSources[videoId] ?: return null
        if (System.currentTimeMillis() < source.expiresAtMs) {
            source
        } else {
            streamSources.remove(videoId)
            null
        }
    }

    private fun putStreamSource(videoId: String, source: StreamSource) = synchronized(streamSources) {
        streamSources[videoId] = source
        while (streamSources.size > 4) {
            val eldestKey = streamSources.entries.firstOrNull()?.key ?: break
            streamSources.remove(eldestKey)
        }
    }

    private fun removeStreamSource(videoId: String) = synchronized(streamSources) {
        streamSources.remove(videoId)
    }

    private fun clearStreamSources() = synchronized(streamSources) {
        streamSources.clear()
    }

    override val notificationId: Int
        get() = if (shouldUseLiveUpdateAsPrimaryNotification()) {
            LiveUpdateNotificationId
        } else {
            NotificationId
        }

    private lateinit var notificationActionReceiver: NotificationActionReceiver

    override fun onBind(intent: Intent?): AndroidBinder {
        super.onBind(intent)
        return binder
    }

    override fun onCreate() {
        super.onCreate()

        bitmapProvider = BitmapProvider(
            bitmapSize = (256 * resources.displayMetrics.density).roundToInt(),
            colorProvider = { isSystemInDarkMode ->
                if (isSystemInDarkMode) Color.BLACK else Color.WHITE
            }
        )

        createNotificationChannel()

        preferences.registerOnSharedPreferenceChangeListener(this)

        val preferences = preferences
        isPersistentQueueEnabled = preferences.getBoolean(persistentQueueKey, false)
        isInvincibilityEnabled = preferences.getBoolean(isInvincibilityEnabledKey, false)
        isAutoDanceFloorArtworkEnabled = preferences.getBoolean(autoDanceFloorArtworkKey, false)
        isShowingThumbnailInLockscreen =
            preferences.getBoolean(isShowingThumbnailInLockscreenKey, false)
        isLiveUpdatesEnabled = preferences.getBoolean(liveUpdatesEnabledKey, true)
        isHidingDefaultMediaNotification =
            preferences.getBoolean(liveUpdatesHideMediaNotificationKey, false)
        liveUpdatePillStyle =
            preferences.getEnum(liveUpdatePillStyleKey, LiveUpdatePillStyle.Waveform)
        liveUpdateIconStyle =
            preferences.getEnum(liveUpdateIconStyleKey, LiveUpdateIconStyle.Thumbnail)
        powerManager = getSystemService()
        audioQuality = preferences.getEnum(audioQualityKey, AudioQuality.Highest)
        audioCodec = preferences.getEnum(audioCodecKey, AudioCodec.Auto)

        val cacheEvictor = when (val size =
            preferences.getEnum(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.`2GB`)) {
            ExoPlayerDiskCacheMaxSize.Unlimited -> NoOpCacheEvictor()
            else -> LeastRecentlyUsedCacheEvictor(size.bytes)
        }

        // TODO: Remove in a future release
        val directory = cacheDir.resolve("exoplayer").also { directory ->
            if (directory.exists()) return@also

            directory.mkdir()

            cacheDir.listFiles()?.forEach { file ->
                if (file.isDirectory && file.name.length == 1 && file.name.isDigitsOnly() || file.extension == "uid") {
                    if (!file.renameTo(directory.resolve(file.name))) {
                        file.deleteRecursively()
                    }
                }
            }

            filesDir.resolve("coil").deleteRecursively()
        }
        cache = SimpleCache(directory, cacheEvictor, StandaloneDatabaseProvider(this))

        player = ExoPlayer.Builder(this, createRendersFactory(), createMediaSourceFactory())
            .setLoadControl(createLoadControl())
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setUsePlatformDiagnostics(false)
            .build()

        player.repeatMode = when {
            preferences.getBoolean(trackLoopEnabledKey, false) -> Player.REPEAT_MODE_ONE
            preferences.getBoolean(queueLoopEnabledKey, true) -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }

        player.skipSilenceEnabled = preferences.getBoolean(skipSilenceKey, false)
        player.addListener(this)
        player.addAnalyticsListener(PlaybackStatsListener(false, this))

        maybeRestorePlayerQueue()

        mediaSession = MediaSession(baseContext, "PlayerService")
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        mediaSession.setCallback(SessionCallback(player))
        mediaSession.setSessionActivity(
            activityPendingIntent<MainActivity>(flags = PendingIntent.FLAG_UPDATE_CURRENT) {
                putExtra("expandPlayerBottomSheet", true)
            }
        )
        mediaSession.setQueueTitle("Up Next")
        mediaSession.setExtras(
            bundleOf(
                "android.media.playback.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_PREVIOUS" to true,
                "android.media.playback.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_NEXT" to true,
                "com.google.android.gms.car.media.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_PREVIOUS" to true,
                "com.google.android.gms.car.media.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_NEXT" to true
            )
        )
        updateMediaSessionPlaybackState()
        updateMediaSessionMetadata()
        mediaSession.isActive = true

        notificationActionReceiver = NotificationActionReceiver(player) {
            if (!player.shouldBePlaying) {
                isLiveUpdateDismissedWhilePaused = true
                cancelLiveUpdateNotification()
            }
        }

        val filter = IntentFilter().apply {
            addAction(Action.play.value)
            addAction(Action.pause.value)
            addAction(Action.next.value)
            addAction(Action.previous.value)
            addAction(Action.dismissLiveUpdate.value)
        }

        registerReceiver(notificationActionReceiver, filter)

        if (isAtLeastAndroid16) {
            screenStateReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    when (intent.action) {
                        Intent.ACTION_SCREEN_ON -> {
                            if (player.shouldBePlaying) {
                                updateLiveUpdateNotification(force = true)
                            }
                        }

                        Intent.ACTION_SCREEN_OFF -> {
                            handler.removeCallbacks(liveUpdateTickRunnable)
                        }
                    }
                }
            }
            registerReceiver(
                screenStateReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                }
            )
        }

        maybeResumePlaybackWhenDeviceConnected()

        AutoDanceFloorBridge.registerTransportController(object : AutoTransportController {
            override fun togglePlayPause() {
                handler.post {
                    if (player.shouldBePlaying) {
                        player.pause()
                    } else {
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        } else if (player.playbackState == Player.STATE_ENDED && player.mediaItemCount > 0) {
                            player.seekToDefaultPosition(0)
                        }
                        player.play()
                    }
                    publishAutoDanceFloorState()
                }
            }

            override fun skipToNext() {
                handler.post {
                    if (player.mediaItemCount > 0) {
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        }
                        runCatching { player.forceSeekToNext() }
                        publishAutoDanceFloorState()
                    }
                }
            }

            override fun skipToPrevious() {
                handler.post {
                    if (player.mediaItemCount > 0) {
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        }
                        runCatching { player.forceSeekToPrevious() }
                        publishAutoDanceFloorState()
                    }
                }
            }
        })
        publishAutoDanceFloorState()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.shouldBePlaying) {
            broadCastPendingIntent<NotificationDismissReceiver>().send()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        maybeSavePlayerQueue()
        danceFloorAnimationJob?.cancel()
        danceFloorAnimationJob = null
        blendDanceFloorRenderJob?.cancel()
        blendDanceFloorRenderJob = null
        stopLiveBlendSessionInternal(clearRemote = false)
        AutoDanceFloorBridge.registerTransportController(null)
        AutoDanceFloorBridge.updateState(AutoDanceFloorState())

        preferences.unregisterOnSharedPreferenceChangeListener(this)

        cancelLiveUpdateNotification()
        clearLiveUpdateArtworkCache()

        player.removeListener(this)
        player.stop()
        player.release()

        unregisterReceiver(notificationActionReceiver)
        screenStateReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        screenStateReceiver = null

        mediaSession.isActive = false
        mediaSession.release()
        cache.release()

        releaseLoudnessEnhancer()

        super.onDestroy()
    }

    override fun shouldBeInvincible(): Boolean {
        return !player.shouldBePlaying
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (bitmapProvider.setDefaultBitmap() && player.currentMediaItem != null) {
            if (!shouldUseLiveUpdateAsPrimaryNotification()) {
                buildDefaultMediaNotification()?.let {
                    notificationManager?.notify(NotificationId, it)
                }
            }
            if (player.shouldBePlaying || shouldUseLiveUpdateAsPrimaryNotification()) {
                updateLiveUpdateNotification(force = true)
            }
        }
        super.onConfigurationChanged(newConfig)
    }

    override fun onPlaybackStatsReady(
        eventTime: AnalyticsListener.EventTime,
        playbackStats: PlaybackStats
    ) {
        val mediaItem =
            eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem

        val totalPlayTimeMs = playbackStats.totalPlayTimeMs

        if (totalPlayTimeMs > 5000) {
            query {
                Database.incrementTotalPlayTimeMs(mediaItem.mediaId, totalPlayTimeMs)
            }
        }

        if (totalPlayTimeMs > 30000) {
            query {
                try {
                    Database.insert(
                        Event(
                            songId = mediaItem.mediaId,
                            timestamp = System.currentTimeMillis(),
                            playTime = totalPlayTimeMs
                        )
                    )
                } catch (_: SQLException) {
                }
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        lastAutoRecoveryMediaId = null
        maybeRecoverPlaybackError()
        maybeNormalizeVolume()
        maybeProcessRadio()

        if (mediaItem == null) {
            bitmapProvider.listener?.invoke(null)
            clearLiveUpdateArtworkCache()
        } else {
            val artworkUri = mediaItem.mediaMetadata.artworkUri
            if (artworkUri != liveUpdateArtworkUri) {
                clearLiveUpdateArtworkCache()
            }
            if (artworkUri == bitmapProvider.lastBitmapUri && bitmapProvider.lastBitmap != null) {
                bitmapProvider.listener?.invoke(bitmapProvider.lastBitmap)
                updateLiveUpdateArtwork(artworkUri, bitmapProvider.lastBitmap)
            }
        }

        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
            updateMediaSessionQueue(player.currentTimeline)
        }

        if (mediaItem == null) {
            hasLiveUpdatePlayedInSession = false
            isLiveUpdateDismissedWhilePaused = false
            cancelLiveUpdateNotification()
        } else if (player.shouldBePlaying || (hasLiveUpdatePlayedInSession && !isLiveUpdateDismissedWhilePaused)) {
            liveUpdateAnimationStep = 0
            updateLiveUpdateNotification(force = true)
        }
        scheduleLiveBlendPush(force = true)
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            updateMediaSessionQueue(timeline)
            scheduleLiveBlendPush(force = false)
        }
    }

    private fun updateMediaSessionQueue(timeline: Timeline) {
        if (timeline.isEmpty || player.currentMediaItemIndex !in 0 until timeline.windowCount) {
            mediaSession.setQueue(emptyList())
            return
        }

        val builder = MediaDescription.Builder()

        val currentMediaItemIndex = player.currentMediaItemIndex
        val lastIndex = timeline.windowCount - 1
        var startIndex = currentMediaItemIndex - 7
        var endIndex = currentMediaItemIndex + 7

        if (startIndex < 0) {
            endIndex -= startIndex
        }

        if (endIndex > lastIndex) {
            startIndex -= (endIndex - lastIndex)
            endIndex = lastIndex
        }

        startIndex = startIndex.coerceAtLeast(0)

        mediaSession.setQueueTitle("Up Next")
        mediaSession.setQueue(
            List(endIndex - startIndex + 1) { index ->
                val mediaItem = timeline.getWindow(index + startIndex, Timeline.Window()).mediaItem
                MediaSession.QueueItem(
                    builder
                        .setMediaId(mediaItem.mediaId)
                        .setTitle(mediaItem.mediaMetadata.title)
                        .setSubtitle(mediaItem.mediaMetadata.artist)
                        .setIconUri(mediaItem.mediaMetadata.artworkUri)
                        .build(),
                    (index + startIndex).toLong()
                )
            }
        )
    }

    override fun onPlayerError(error: PlaybackException) {
        Log.e("PlayerService", "Playback error: code=${error.errorCodeName}", error)
        clearStreamSources()

        val mediaId = player.currentMediaItem?.mediaId ?: return
        if (lastAutoRecoveryMediaId == mediaId) return

        val isFormatMismatch = error.hasCause<StreamFormatMismatchException>()
        val shouldEvictCache = isFormatMismatch || when (error.errorCode) {
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> true
            else -> false
        }
        val shouldAutoRecover = shouldEvictCache ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS

        if (!shouldAutoRecover) return

        lastAutoRecoveryMediaId = mediaId
        if (shouldEvictCache) {
            runCatching { cache.removeResource(mediaId) }
        }

        val resumeIndex = player.currentMediaItemIndex
        val resumePosition = player.currentPosition.coerceAtLeast(0L)
        Log.w(
            "PlayerService",
            "Auto-recovering ${error.errorCodeName} for $mediaId (evictCache=$shouldEvictCache, pos=${resumePosition}ms)"
        )
        if (resumeIndex != C.INDEX_UNSET) {
            player.seekTo(resumeIndex, resumePosition)
        }
        player.prepare()
    }

    private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is T) return true
            current = current.cause
        }
        return false
    }

    private fun maybeRecoverPlaybackError() {
        if (player.playerError != null) {
            player.prepare()
        }
    }

    private fun maybeProcessRadio() {
        radio?.let { radio ->
            if (player.mediaItemCount - player.currentMediaItemIndex <= 3) {
                coroutineScope.launch(Dispatchers.Main) {
                    player.addMediaItems(radio.process())
                }
            }
        }
    }

    private fun maybeSavePlayerQueue() {
        if (!isPersistentQueueEnabled) return

        val mediaItems = player.currentTimeline.mediaItems
        val mediaItemIndex = player.currentMediaItemIndex
        val mediaItemPosition = player.currentPosition

        mediaItems.mapIndexed { index, mediaItem ->
            QueuedMediaItem(
                mediaItem = mediaItem,
                position = if (index == mediaItemIndex) mediaItemPosition else null
            )
        }.let { queuedMediaItems ->
            query {
                Database.clearQueue()
                Database.insert(queuedMediaItems)
            }
        }
    }

    private fun maybeRestorePlayerQueue() {
        if (!isPersistentQueueEnabled) return

        query {
            val queuedSong = Database.queue()
            Database.clearQueue()

            if (queuedSong.isEmpty()) return@query

            val index = queuedSong.indexOfFirst { it.position != null }.coerceAtLeast(0)

            runBlocking(Dispatchers.Main) {
                player.setMediaItems(
                    queuedSong.map { mediaItem ->
                        mediaItem.mediaItem.buildUpon()
                            .setUri(mediaItem.mediaItem.mediaId)
                            .setCustomCacheKey(mediaItem.mediaItem.mediaId)
                            .build().apply {
                                mediaMetadata.extras?.putBoolean("isFromPersistentQueue", true)
                            }
                    },
                    index,
                    queuedSong[index].position ?: C.TIME_UNSET
                )
                player.prepare()

                val initialNotification = notification()
                if (initialNotification != null) {
                    val id = notificationId
                    isNotificationStarted = true
                    foregroundNotificationId = id
                    startForegroundService(this@PlayerService, intent<PlayerService>())
                    startForeground(id, initialNotification)
                }
            }
        }
    }

    private fun maybeNormalizeVolume() {
        if (!preferences.getBoolean(volumeNormalizationKey, false)) {
            releaseLoudnessEnhancer()
            volumeNormalizationJob?.cancel()
            player.volume = 1f
            return
        }

        player.currentMediaItem?.mediaId?.let { songId ->
            volumeNormalizationJob?.cancel()
            volumeNormalizationJob = coroutineScope.launch(Dispatchers.Main) {
                Database.loudnessDb(songId).cancellable().collectLatest { loudnessDb ->
                    applyLoudnessNormalization(loudnessDb)
                }
            }
        }
    }

    private fun applyLoudnessNormalization(loudnessDb: Float?) {
        if (loudnessDb == null || !loudnessDb.isFinite()) {
            player.volume = 1f
            releaseLoudnessEnhancer()
            return
        }

        // YouTube loudnessDb is relative to -14 LUFS:
        // positive = louder than -14 LUFS (attenuate cleanly via linear volume without compression),
        // negative = quieter than -14 LUFS (apply gentle, capped positive gain).
        val gainDb = (-loudnessDb).coerceIn(-20f, 6f)
        if (gainDb <= 0f) {
            player.volume = 10f.pow(gainDb / 20f).coerceIn(0.05f, 1f)
            releaseLoudnessEnhancer()
        } else {
            player.volume = 1f
            try {
                val enhancer = loudnessEnhancer ?: LoudnessEnhancer(player.audioSessionId).also {
                    loudnessEnhancer = it
                }
                enhancer.setTargetGain((gainDb * 100f).roundToInt().coerceIn(0, 600))
                enhancer.enabled = true
            } catch (_: Exception) {
                releaseLoudnessEnhancer()
            }
        }
    }

    private fun releaseLoudnessEnhancer() {
        try {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
        } catch (_: Exception) {
        } finally {
            loudnessEnhancer = null
        }
    }

    private fun shouldRenderDanceFloorArtwork(): Boolean =
        player.currentMediaItem != null &&
            (activeLiveBlendRoom != null || (isAutoDanceFloorArtworkEnabled && isCarMediaClientConnected))

    private fun updateMediaSessionMetadata(publishAutoState: Boolean = true) {
        val currentMediaItem = player.currentMediaItem
        val artworkUri = currentMediaItem?.mediaMetadata?.artworkUri
        if (artworkUri != null && artworkUri != bitmapProvider.lastUri) {
            bitmapProvider.load(artworkUri) {
                maybeShowSongCoverInLockScreen()
            }
        }

        val liveRoom = activeLiveBlendRoom
        val liveStatus = _liveBlendStatus.value
        val useDanceFloorArtwork = shouldRenderDanceFloorArtwork() && blendDanceFloorBitmap != null
        val shouldIncludeArtworkBitmap =
            useDanceFloorArtwork || isAtLeastAndroid13 || isShowingThumbnailInLockscreen || isMediaBrowserConnected
        val artworkBitmap = if (useDanceFloorArtwork) {
            blendDanceFloorBitmap
        } else if (shouldIncludeArtworkBitmap && currentMediaItem != null) {
            bitmapProvider.bitmap
        } else {
            null
        }

        val metadataBuilder = MediaMetadata.Builder()

        currentMediaItem?.mediaId?.let { mediaId ->
            metadataBuilder.putString(MediaMetadata.METADATA_KEY_MEDIA_ID, mediaId)
        }

        if (artworkBitmap != null) {
            metadataBuilder
                .putBitmap(MediaMetadata.METADATA_KEY_ART, artworkBitmap)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artworkBitmap)
                .putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artworkBitmap)
        }

        // Omit raw cover URI when showing Dance Floor bitmap so Android Auto does not
        // fetch and overwrite our Dance Floor card with the YouTube thumbnail URL.
        if (!useDanceFloorArtwork) {
            artworkUri?.toString()?.let { uriString ->
                metadataBuilder
                    .putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, uriString)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI, uriString)
            }
        }

        val baseTitle = player.mediaMetadata.title?.toString().orEmpty()
        val displayTitle = if (isAtLeastAndroid13 && player.currentMediaItemIndex == 0 && baseTitle.isNotEmpty()) {
            "$baseTitle "
        } else {
            baseTitle
        }
        if (displayTitle.isNotEmpty()) {
            metadataBuilder.putText(MediaMetadata.METADATA_KEY_TITLE, displayTitle)
            metadataBuilder.putText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, baseTitle)
        }
        val artist = player.mediaMetadata.artist
        if (!artist.isNullOrBlank()) {
            metadataBuilder.putText(MediaMetadata.METADATA_KEY_ARTIST, artist)
            metadataBuilder.putText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, artist)
        }

        val albumLine = if (liveRoom != null) {
            val roomLabel = liveStatus?.roomName?.takeIf { it.isNotBlank() }
                ?: activeLiveBlendRoomName?.takeIf { it.isNotBlank() }
                ?: "Live Blend"
            val cheer = liveStatus?.cheerCount ?: 0
            val skip = liveStatus?.skipCount ?: 0
            val threshold = (liveStatus?.skipThreshold ?: 1).coerceAtLeast(1)
            "$roomLabel · Cheer $cheer · Skip $skip/$threshold"
        } else {
            player.mediaMetadata.albumTitle
        }
        if (!albumLine.isNullOrBlank()) {
            metadataBuilder.putText(MediaMetadata.METADATA_KEY_ALBUM, albumLine)
            metadataBuilder.putText(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION, albumLine)
        }

        if (player.duration != C.TIME_UNSET && player.duration > 0L) {
            metadataBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, player.duration)
        }

        mediaSession.setMetadata(metadataBuilder.build())
        if (publishAutoState) {
            publishAutoDanceFloorState()
        }
    }

    private fun updateMediaSessionPlaybackState() {
        val rawState = player.androidPlaybackState
        val sessionState = if (rawState == PlaybackState.STATE_NONE) {
            PlaybackState.STATE_STOPPED
        } else {
            rawState
        }
        val playbackSpeed = if (sessionState == PlaybackState.STATE_PLAYING) {
            player.playbackParameters.speed
        } else {
            0f
        }
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L)

        val playbackState = PlaybackState.Builder()
            .setActions(supportedPlaybackActions)
            .setState(sessionState, positionMs, playbackSpeed)
            .setBufferedPosition(bufferedPositionMs)
            .build()

        mediaSession.setPlaybackState(playbackState)
    }

    private fun loadDefaultQueue(playWhenReady: Boolean) {
        handler.post {
            if (player.mediaItemCount > 0) {
                if (player.playbackState == Player.STATE_IDLE) {
                    player.prepare()
                } else if (player.playbackState == Player.STATE_ENDED && playWhenReady) {
                    player.seekToDefaultPosition(0)
                }
                if (playWhenReady) {
                    player.play()
                }
                updateMediaSessionPlaybackState()
                updateMediaSessionMetadata()
                return@post
            }

            coroutineScope.launch(Dispatchers.IO) {
                val queued = Database.queue()
                val itemsToLoad: List<MediaItem>
                val startIndex: Int
                val startPositionMs: Long

                if (queued.isNotEmpty()) {
                    startIndex = queued.indexOfFirst { it.position != null }.coerceAtLeast(0)
                    startPositionMs = queued[startIndex].position ?: C.TIME_UNSET
                    itemsToLoad = queued.map { queuedItem ->
                        queuedItem.mediaItem.buildUpon()
                            .setUri(queuedItem.mediaItem.mediaId)
                            .setCustomCacheKey(queuedItem.mediaItem.mediaId)
                            .build()
                    }
                } else {
                    val fallbackSongs = Database.songsByPlayTimeDesc().first().take(30)
                        .ifEmpty { Database.favorites().first() }
                    itemsToLoad = fallbackSongs.map { it.asMediaItem }
                    startIndex = 0
                    startPositionMs = C.TIME_UNSET
                }

                if (itemsToLoad.isEmpty()) return@launch

                withContext(Dispatchers.Main) {
                    if (player.mediaItemCount == 0) {
                        player.setMediaItems(itemsToLoad, startIndex, startPositionMs)
                    }
                    player.playWhenReady = playWhenReady
                    player.prepare()
                    if (playWhenReady) {
                        player.play()
                    }
                }
            }
        }
    }

    private fun playFromSearchQueryInternal(query: String?, playWhenReady: Boolean) {
        val trimmed = query?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            loadDefaultQueue(playWhenReady)
            return
        }

        coroutineScope.launch(Dispatchers.IO) {
            val localMatches = runCatching {
                Database.search("%$trimmed%").first()
            }.getOrDefault(emptyList())

            val mediaItems = if (localMatches.isNotEmpty()) {
                localMatches.map { it.asMediaItem }
            } else {
                runCatching {
                    Innertube.searchPage(
                        body = SearchBody(
                            query = trimmed,
                            params = Innertube.SearchFilter.Song.value
                        ),
                        fromMusicShelfRendererContent = Innertube.SongItem.Companion::from
                    )?.getOrNull()?.items.orEmpty().map { it.asMediaItem }
                }.getOrDefault(emptyList())
            }

            if (mediaItems.isEmpty()) return@launch

            withContext(Dispatchers.Main) {
                if (playWhenReady) {
                    player.forcePlayAtIndex(mediaItems, 0)
                } else {
                    player.setMediaItems(mediaItems, 0, C.TIME_UNSET)
                    player.playWhenReady = false
                    player.prepare()
                }
            }
        }
    }

    private fun publishAutoDanceFloorState() {
        val status = _liveBlendStatus.value
        val fallbackRoomName = activeLiveBlendRoomName ?: "ViMusic Dance Floor"
        val fallbackHostName = preferences.getString(blendHostNameKey, "Host")?.trim().orEmpty().ifEmpty { "Host" }
        val hostAvatar = BlendHostAvatarStore.loadCustomHostAvatar(preferences)
        val trackTitle = player.mediaMetadata.title?.toString()?.trim().orEmpty()
        val trackArtist = player.mediaMetadata.artist?.toString()?.trim().orEmpty()
        val albumArt = bitmapProvider.lastBitmap?.takeIf { !it.isRecycled }
        val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val positionMs = player.currentPosition.coerceAtLeast(0L)

        AutoDanceFloorBridge.updateState(
            BlendDanceFloorRenderer.toAutoState(
                isLiveBlendActive = activeLiveBlendRoom != null,
                status = status,
                fallbackRoomName = fallbackRoomName,
                fallbackHostName = fallbackHostName,
                trackTitle = trackTitle,
                trackArtist = trackArtist,
                isPlaying = player.shouldBePlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                albumArt = albumArt,
                hostAvatar = hostAvatar
            )
        )
    }

    private fun syncDanceFloorAnimationLoop() {
        val shouldAnimate = shouldRenderDanceFloorArtwork() && player.isPlaying
        if (!shouldAnimate) {
            danceFloorAnimationJob?.cancel()
            danceFloorAnimationJob = null
            return
        }
        if (danceFloorAnimationJob?.isActive == true) return
        danceFloorAnimationJob = coroutineScope.launch(Dispatchers.Main) {
            while (isActive && shouldRenderDanceFloorArtwork() && player.isPlaying) {
                delay(DanceFloorArtworkFrameIntervalMs)
                if (!shouldRenderDanceFloorArtwork() || !player.isPlaying) break
                danceFloorAnimTimeSec += DanceFloorArtworkFrameStepSec
                if (danceFloorAnimTimeSec > 3600f) {
                    danceFloorAnimTimeSec %= 60f
                }
                refreshBlendDanceFloorArtwork(force = true, animatedFrame = true)
            }
        }
    }

    private fun refreshBlendDanceFloorArtwork(
        force: Boolean = false,
        animatedFrame: Boolean = false
    ) {
        if (!shouldRenderDanceFloorArtwork()) {
            danceFloorAnimationJob?.cancel()
            danceFloorAnimationJob = null
            blendDanceFloorRenderJob?.cancel()
            blendDanceFloorRenderJob = null
            val hadBitmap = blendDanceFloorBitmap != null
            blendDanceFloorBitmap = null
            lastBlendDanceFloorRenderKey = null
            if (hadBitmap || force) {
                updateMediaSessionMetadata()
            }
            return
        }

        val liveRoom = activeLiveBlendRoom
        val isLiveBlend = liveRoom != null
        val status = if (isLiveBlend) _liveBlendStatus.value else null
        val fallbackRoomName = if (isLiveBlend) {
            activeLiveBlendRoomName ?: "Live Blend"
        } else {
            "ViMusic Dance Floor"
        }
        val fallbackHostName = preferences.getString(blendHostNameKey, "Host")?.trim().orEmpty().ifEmpty { "Host" }
        val hostAvatar = BlendHostAvatarStore.loadCustomHostAvatar(preferences)
        val trackTitle = player.mediaMetadata.title?.toString()?.trim().orEmpty()
        val trackArtist = player.mediaMetadata.artist?.toString()?.trim().orEmpty()
        val isPlaying = player.shouldBePlaying
        val albumArt = bitmapProvider.lastBitmap?.takeIf { !it.isRecycled }
        val renderKey = BlendDanceFloorRenderer.buildRenderKey(
            status = status,
            fallbackRoomName = fallbackRoomName,
            fallbackHostName = fallbackHostName,
            trackTitle = trackTitle,
            hasAlbumArt = albumArt != null,
            hostAvatar = hostAvatar,
            isLiveBlendActive = isLiveBlend,
            trackArtist = trackArtist,
            isPlaying = isPlaying
        )
        if (!animatedFrame && !force && renderKey == lastBlendDanceFloorRenderKey && blendDanceFloorBitmap != null) {
            syncDanceFloorAnimationLoop()
            return
        }

        val frameTimeSec = if (isPlaying) danceFloorAnimTimeSec else 0f
        val sizePx = if (isCarMediaClientConnected && isPlaying) 480 else 640

        blendDanceFloorRenderJob?.cancel()
        blendDanceFloorRenderJob = coroutineScope.launch(Dispatchers.Default) {
            val rendered = runCatching {
                BlendDanceFloorRenderer.render(
                    status = status,
                    fallbackRoomName = fallbackRoomName,
                    fallbackHostName = fallbackHostName,
                    trackTitle = trackTitle,
                    albumArt = albumArt,
                    sizePx = sizePx,
                    hostAvatar = hostAvatar,
                    isLiveBlendActive = isLiveBlend,
                    trackArtist = trackArtist,
                    isPlaying = isPlaying,
                    timeSec = frameTimeSec
                )
            }.getOrNull() ?: return@launch

            withContext(Dispatchers.Main) {
                if (!shouldRenderDanceFloorArtwork()) return@withContext
                if (isLiveBlend && activeLiveBlendRoom?.roomCode != liveRoom?.roomCode) return@withContext
                blendDanceFloorBitmap = rendered
                lastBlendDanceFloorRenderKey = renderKey
                updateMediaSessionMetadata(publishAutoState = !animatedFrame)
                syncDanceFloorAnimationLoop()
            }
        }
    }

    private fun maybeShowSongCoverInLockScreen() {
        if (shouldRenderDanceFloorArtwork()) {
            refreshBlendDanceFloorArtwork(force = true)
        } else {
            updateMediaSessionMetadata()
        }
    }

    @SuppressLint("NewApi")
    private fun maybeResumePlaybackWhenDeviceConnected() {
        if (!isAtLeastAndroid6) return

        if (preferences.getBoolean(resumePlaybackWhenDeviceConnectedKey, false)) {
            if (audioManager == null) {
                audioManager = getSystemService(AUDIO_SERVICE) as AudioManager?
            }

            audioDeviceCallback = object : AudioDeviceCallback() {
                private fun canPlayMusic(audioDeviceInfo: AudioDeviceInfo): Boolean {
                    if (!audioDeviceInfo.isSink) return false

                    return audioDeviceInfo.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                            audioDeviceInfo.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            audioDeviceInfo.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            audioDeviceInfo.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }

                override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
                    if (!player.isPlaying && addedDevices.any(::canPlayMusic)) {
                        player.play()
                    }
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) = Unit
            }

            audioManager?.registerAudioDeviceCallback(audioDeviceCallback, handler)

        } else {
            audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
            audioDeviceCallback = null
        }
    }

    private fun sendOpenEqualizerIntent() {
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            }
        )
    }

    private fun sendCloseEqualizerIntent() {
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
            }
        )
    }

    private val Player.androidPlaybackState: Int
        get() = when (playbackState) {
            Player.STATE_BUFFERING -> if (playWhenReady) PlaybackState.STATE_BUFFERING else PlaybackState.STATE_PAUSED
            Player.STATE_READY -> if (playWhenReady) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            Player.STATE_ENDED -> PlaybackState.STATE_STOPPED
            Player.STATE_IDLE -> PlaybackState.STATE_NONE
            else -> PlaybackState.STATE_NONE
        }

    override fun onEvents(player: Player, events: Player.Events) {
        if (player.duration != C.TIME_UNSET ||
            events.containsAny(Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)
        ) {
            updateMediaSessionMetadata()
            if (shouldRenderDanceFloorArtwork() &&
                events.containsAny(Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)
            ) {
                refreshBlendDanceFloorArtwork(force = false)
            }
        }

        updateMediaSessionPlaybackState()
        publishAutoDanceFloorState()

        if (events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY
            )
        ) {
            if (player.playbackState == Player.STATE_READY && player.playerError == null) {
                lastAutoRecoveryMediaId = null
            }
            if (shouldRenderDanceFloorArtwork()) {
                refreshBlendDanceFloorArtwork(force = false)
            } else {
                syncDanceFloorAnimationLoop()
            }
            syncPlaybackNotifications(forceLiveUpdate = true)
            scheduleLiveBlendPush(force = false)
        } else if (events.contains(Player.EVENT_MEDIA_METADATA_CHANGED) && player.shouldBePlaying) {
            updateLiveUpdateNotification(force = true)
            scheduleLiveBlendPush(force = false)
        }
    }

    private fun startLiveBlendSessionInternal(room: BlendRoom) {
        if (room.hostSecret.isNullOrBlank()) return
        activeLiveBlendRoom = room
        _activeLiveBlendPlaylistId.value = room.playlistId
        lastBlendSkippedTrackId = null
        lastBlendDanceFloorRenderKey = null

        coroutineScope.launch(Dispatchers.IO) {
            val playlistName = runCatching { Database.playlistOnce(room.playlistId)?.name }.getOrNull()
            runCatching { BlendPickerStore.load(room.playlistId) }
            withContext(Dispatchers.Main) {
                if (activeLiveBlendRoom?.roomCode == room.roomCode) {
                    activeLiveBlendRoomName = playlistName ?: "Live Blend"
                    refreshBlendDanceFloorArtwork(force = true)
                    scheduleLiveBlendPush(force = true)
                }
            }
        }

        refreshBlendDanceFloorArtwork(force = true)
        scheduleLiveBlendPush(force = true)

        blendLiveHeartbeatJob?.cancel()
        blendLiveHeartbeatJob = coroutineScope.launch(Dispatchers.Main) {
            while (isActive && activeLiveBlendRoom != null) {
                val intervalMs = if (player.isPlaying) 4_000L else 10_000L
                delay(intervalMs)
                if (activeLiveBlendRoom != null) {
                    scheduleLiveBlendPush(force = true)
                }
            }
        }
    }

    private fun stopLiveBlendSessionInternal(clearRemote: Boolean) {
        val room = activeLiveBlendRoom
        activeLiveBlendRoom = null
        activeLiveBlendRoomName = null
        _activeLiveBlendPlaylistId.value = null
        _liveBlendStatus.value = null
        lastBlendSkippedTrackId = null
        blendLiveHeartbeatJob?.cancel()
        blendLiveHeartbeatJob = null
        blendLiveSyncJob?.cancel()
        blendLiveSyncJob = null
        blendDanceFloorRenderJob?.cancel()
        blendDanceFloorRenderJob = null
        blendDanceFloorBitmap = null
        lastBlendDanceFloorRenderKey = null
        if (shouldRenderDanceFloorArtwork()) {
            refreshBlendDanceFloorArtwork(force = true)
        } else {
            danceFloorAnimationJob?.cancel()
            danceFloorAnimationJob = null
            updateMediaSessionMetadata()
        }

        if (clearRemote && room != null && !room.hostSecret.isNullOrBlank()) {
            coroutineScope.launch(Dispatchers.IO) {
                BlendApiClient.pushLivePlayback(
                    serverUrl = room.serverUrl,
                    code = room.roomCode,
                    hostSecret = room.hostSecret,
                    nowPlaying = null
                )
            }
        }
    }

    private fun captureBlendNowPlayingSnapshot(): BlendNowPlayingPayload? {
        val current = player.currentMediaItem ?: return null
        val meta = current.mediaMetadata
        val title = meta.title?.toString()?.trim().orEmpty()
        if (title.isEmpty()) return null

        val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val timeline = player.currentTimeline
        val currentIdx = player.currentMediaItemIndex
        val window = Timeline.Window()
        val livePlaylistId = activeLiveBlendRoom?.playlistId
        val currentPickers = livePlaylistId
            ?.let { BlendPickerStore.pickersFor(it, current.mediaId) }
            .orEmpty()
        val upNext = buildList {
            if (!timeline.isEmpty && currentIdx >= 0) {
                val maxEnd = minOf(timeline.windowCount - 1, currentIdx + 6)
                for (i in (currentIdx + 1)..maxEnd) {
                    val item = timeline.getWindow(i, window).mediaItem
                    val t = item.mediaMetadata.title?.toString()?.trim().orEmpty()
                    if (t.isNotEmpty()) {
                        val itemPickers = livePlaylistId
                            ?.let { BlendPickerStore.pickersFor(it, item.mediaId) }
                            .orEmpty()
                        add(
                            BlendUpNextTrackDto(
                                trackId = item.mediaId,
                                title = t,
                                artists = item.mediaMetadata.artist?.toString()?.trim().orEmpty(),
                                thumbnailUrl = item.mediaMetadata.artworkUri?.toString(),
                                durationMs = 0L,
                                pickers = itemPickers
                            )
                        )
                    }
                }
            }
        }

        return BlendNowPlayingPayload(
            trackId = current.mediaId,
            title = title,
            artists = meta.artist?.toString()?.trim().orEmpty(),
            thumbnailUrl = meta.artworkUri?.toString(),
            durationMs = durationMs,
            positionMs = positionMs,
            isPlaying = player.isPlaying,
            source = "youtube",
            pickerName = currentPickers.firstOrNull(),
            pickers = currentPickers,
            upNext = upNext
        )
    }

    private fun scheduleLiveBlendPush(force: Boolean) {
        val room = activeLiveBlendRoom ?: return
        val secret = room.hostSecret?.takeIf { it.isNotBlank() } ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastBlendPushAtMs < 650L) return
        lastBlendPushAtMs = now

        val snapshot = captureBlendNowPlayingSnapshot()
        val hostName = preferences.getString(blendHostNameKey, "Host")?.trim().orEmpty().ifEmpty { "Host" }
        val customHostAvatar = BlendHostAvatarStore.loadCustomHostAvatar(preferences)
            ?.let(BlendHostAvatarStore::toBlendAvatarDto)
        blendLiveSyncJob?.cancel()
        blendLiveSyncJob = coroutineScope.launch(Dispatchers.IO) {
            val result = BlendApiClient.pushLivePlayback(
                serverUrl = room.serverUrl,
                code = room.roomCode,
                hostSecret = secret,
                nowPlaying = snapshot,
                hostName = hostName,
                hostAvatar = customHostAvatar,
                syncHostAvatar = true
            )
            result.onSuccess { status ->
                _liveBlendStatus.value = status
                withContext(Dispatchers.Main) {
                    if (activeLiveBlendRoom?.roomCode == room.roomCode) {
                        if (status.roomName.isNotBlank()) {
                            activeLiveBlendRoomName = status.roomName
                        }
                        publishAutoDanceFloorState()
                        refreshBlendDanceFloorArtwork(force = false)
                    }
                }
                val skipTrackId = status.shouldSkipTrackId
                val effectiveSkipThreshold = BlendDanceFloorRenderer.effectiveSkipThreshold(status)
                if (
                    snapshot != null &&
                    skipTrackId != null &&
                    skipTrackId == snapshot.trackId &&
                    status.skipCount >= effectiveSkipThreshold &&
                    lastBlendSkippedTrackId != skipTrackId
                ) {
                    lastBlendSkippedTrackId = skipTrackId
                    withContext(Dispatchers.Main) {
                        if (
                            activeLiveBlendRoom?.roomCode == room.roomCode &&
                            player.currentMediaItem?.mediaId == skipTrackId
                        ) {
                            runCatching { player.forceSeekToNext() }
                            runCatching { toast("Crowd voted to skip!") }
                        }
                    }
                }
            }
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String) {
        when (key) {
            persistentQueueKey -> isPersistentQueueEnabled =
                sharedPreferences.getBoolean(key, isPersistentQueueEnabled)

            volumeNormalizationKey -> maybeNormalizeVolume()

            audioQualityKey -> {
                audioQuality = sharedPreferences.getEnum(key, AudioQuality.Highest)
                clearStreamSources()
            }

            audioCodecKey -> {
                audioCodec = sharedPreferences.getEnum(key, AudioCodec.Auto)
                clearStreamSources()
            }

            resumePlaybackWhenDeviceConnectedKey -> maybeResumePlaybackWhenDeviceConnected()

            isInvincibilityEnabledKey -> isInvincibilityEnabled =
                sharedPreferences.getBoolean(key, isInvincibilityEnabled)

            skipSilenceKey -> player.skipSilenceEnabled = sharedPreferences.getBoolean(key, false)
            isShowingThumbnailInLockscreenKey -> {
                isShowingThumbnailInLockscreen = sharedPreferences.getBoolean(key, true)
                maybeShowSongCoverInLockScreen()
            }

            liveUpdatesEnabledKey -> {
                isLiveUpdatesEnabled = sharedPreferences.getBoolean(key, true)
                liveUpdateAnimationStep = 0
                syncPlaybackNotifications(forceLiveUpdate = true)
            }

            liveUpdatesHideMediaNotificationKey -> {
                isHidingDefaultMediaNotification = sharedPreferences.getBoolean(key, false)
                syncPlaybackNotifications(forceLiveUpdate = true)
            }

            liveUpdatePillStyleKey -> {
                liveUpdatePillStyle =
                    sharedPreferences.getEnum(key, LiveUpdatePillStyle.Waveform)
                liveUpdateAnimationStep = 0
                updateLiveUpdateNotification(force = true)
            }

            liveUpdateIconStyleKey -> {
                liveUpdateIconStyle =
                    sharedPreferences.getEnum(key, LiveUpdateIconStyle.Thumbnail)
                liveUpdateAnimationStep = 0
                updateLiveUpdateNotification(force = true)
            }

            trackLoopEnabledKey, queueLoopEnabledKey -> {
                player.repeatMode = when {
                    preferences.getBoolean(trackLoopEnabledKey, false) -> Player.REPEAT_MODE_ONE
                    preferences.getBoolean(queueLoopEnabledKey, true) -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                }
            }

            blendHostAvatarKey, blendHostNameKey -> {
                publishAutoDanceFloorState()
                refreshBlendDanceFloorArtwork(force = true)
                scheduleLiveBlendPush(force = true)
            }

            autoDanceFloorArtworkKey -> {
                isAutoDanceFloorArtworkEnabled = sharedPreferences.getBoolean(key, false)
                refreshBlendDanceFloorArtwork(force = true)
            }
        }
    }

    private fun shouldUseLiveUpdateAsPrimaryNotification(): Boolean =
        isAtLeastAndroid16 &&
            isLiveUpdatesEnabled &&
            isHidingDefaultMediaNotification &&
            LiveUpdateHelper.canPostPromotedNotifications(this)

    private fun syncPlaybackNotifications(forceLiveUpdate: Boolean = true) {
        if (player.currentMediaItem == null) {
            isNotificationStarted = false
            foregroundNotificationId = null
            makeInvincible(false)
            stopForeground(false)
            sendCloseEqualizerIntent()
            notificationManager?.cancel(NotificationId)
            cancelLiveUpdateNotification()
            return
        }

        val useLiveUpdateAsPrimary = shouldUseLiveUpdateAsPrimaryNotification()
        if (useLiveUpdateAsPrimary) {
            if (player.shouldBePlaying) {
                val needsForeground =
                    !isNotificationStarted || foregroundNotificationId != LiveUpdateNotificationId
                val posted = updateLiveUpdateNotification(
                    force = forceLiveUpdate || needsForeground,
                    promoteToForeground = needsForeground
                )
                if (posted) {
                    notificationManager?.cancel(NotificationId)
                    return
                }
            } else {
                val wasStarted = isNotificationStarted
                isNotificationStarted = false
                foregroundNotificationId = null
                if (wasStarted) {
                    stopForeground(false)
                    sendCloseEqualizerIntent()
                }
                makeInvincible(true)
                notificationManager?.cancel(NotificationId)
                updateLiveUpdateNotification(force = forceLiveUpdate)
                return
            }
        }

        val defaultNotification = buildDefaultMediaNotification()
        if (defaultNotification == null) {
            isNotificationStarted = false
            foregroundNotificationId = null
            makeInvincible(false)
            stopForeground(false)
            sendCloseEqualizerIntent()
            notificationManager?.cancel(NotificationId)
            cancelLiveUpdateNotification()
            return
        }

        if (player.shouldBePlaying) {
            if (!isNotificationStarted || foregroundNotificationId != NotificationId) {
                val wasStarted = isNotificationStarted
                isNotificationStarted = true
                foregroundNotificationId = NotificationId
                startForegroundService(this@PlayerService, intent<PlayerService>())
                startForeground(NotificationId, defaultNotification)
                makeInvincible(false)
                if (!wasStarted) {
                    sendOpenEqualizerIntent()
                }
            } else {
                notificationManager?.notify(NotificationId, defaultNotification)
            }
        } else {
            val wasStarted = isNotificationStarted
            isNotificationStarted = false
            foregroundNotificationId = null
            if (wasStarted) {
                stopForeground(false)
                sendCloseEqualizerIntent()
            }
            makeInvincible(true)
            notificationManager?.notify(NotificationId, defaultNotification)
        }

        updateLiveUpdateNotification(force = forceLiveUpdate)
    }

    override fun notification(): Notification? {
        if (player.currentMediaItem == null) return null
        if (shouldUseLiveUpdateAsPrimaryNotification()) {
            if (!player.shouldBePlaying && isLiveUpdateDismissedWhilePaused) {
                return null
            }
            val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
            val positionMs = player.currentPosition.coerceAtLeast(0L)
            return buildLiveUpdateNotification(
                isPlaying = player.shouldBePlaying,
                durationMs = durationMs,
                positionMs = positionMs
            )
        }
        return buildDefaultMediaNotification()
    }

    private fun buildDefaultMediaNotification(): Notification? {
        if (player.currentMediaItem == null) return null

        val playIntent = Action.play.pendingIntent
        val pauseIntent = Action.pause.pendingIntent
        val nextIntent = Action.next.pendingIntent
        val prevIntent = Action.previous.pendingIntent

        val mediaMetadata = player.mediaMetadata

        val builder = if (isAtLeastAndroid8) {
            Notification.Builder(applicationContext, NotificationChannelId)
        } else {
            Notification.Builder(applicationContext)
        }
            .setContentTitle(mediaMetadata.title)
            .setContentText(mediaMetadata.artist)
            .setSubText(player.playerError?.toUserFriendlyMessage())
            .setLargeIcon(bitmapProvider.bitmap)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSmallIcon(player.playerError?.let { R.drawable.alert_circle }
                ?: R.drawable.app_icon)
            .setOngoing(false)
            .setContentIntent(activityPendingIntent<MainActivity>(
                flags = PendingIntent.FLAG_UPDATE_CURRENT
            ) {
                putExtra("expandPlayerBottomSheet", true)
            })
            .setDeleteIntent(broadCastPendingIntent<NotificationDismissReceiver>())
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setStyle(
                Notification.MediaStyle()
                    .setShowActionsInCompactView(0, 1, 2)
                    .setMediaSession(mediaSession.sessionToken)
            )
            .addAction(R.drawable.play_skip_back, "Skip back", prevIntent)
            .addAction(
                if (player.shouldBePlaying) R.drawable.pause else R.drawable.play,
                if (player.shouldBePlaying) "Pause" else "Play",
                if (player.shouldBePlaying) pauseIntent else playIntent
            )
            .addAction(R.drawable.play_skip_forward, "Skip forward", nextIntent)

        val artworkUri = mediaMetadata.artworkUri
        bitmapProvider.load(artworkUri) { bitmap ->
            maybeShowSongCoverInLockScreen()
            if (!shouldUseLiveUpdateAsPrimaryNotification() && player.currentMediaItem != null) {
                notificationManager?.notify(NotificationId, builder.setLargeIcon(bitmap).build())
            }
            if (artworkUri == player.mediaMetadata.artworkUri) {
                updateLiveUpdateArtwork(artworkUri, bitmapProvider.lastBitmap)
            }
        }

        return builder.build()
    }

    private fun isScreenInteractive(): Boolean = powerManager?.isInteractive != false

    private fun clearLiveUpdateArtworkCache() {
        liveUpdateArtworkJob?.cancel()
        liveUpdateArtworkJob = null
        liveUpdateArtworkUri = null
        liveUpdateArtworkBitmap = null
        liveUpdateRoundedArtwork = null
        liveUpdateThumbnailIcon = null
    }

    private fun updateLiveUpdateArtwork(artworkUri: Uri?, bitmap: Bitmap?) {
        if (!isAtLeastAndroid16) return
        if (artworkUri == null || bitmap == null) {
            if (artworkUri == null) {
                clearLiveUpdateArtworkCache()
            }
            return
        }
        if (artworkUri == liveUpdateArtworkUri && bitmap === liveUpdateArtworkBitmap) return

        liveUpdateArtworkJob?.cancel()
        liveUpdateArtworkUri = artworkUri
        liveUpdateArtworkBitmap = bitmap
        liveUpdateRoundedArtwork = null
        liveUpdateThumbnailIcon = null

        liveUpdateArtworkJob = coroutineScope.launch(Dispatchers.Default) {
            val thumbnailIcon = runCatching { LiveUpdateHelper.createThumbnailIcon(bitmap) }.getOrNull()
            val roundedArtwork = runCatching { LiveUpdateHelper.createLargeArtworkBitmap(bitmap) }.getOrNull()

            withContext(Dispatchers.Main) {
                if (liveUpdateArtworkUri != artworkUri || liveUpdateArtworkBitmap !== bitmap) return@withContext
                val changed =
                    thumbnailIcon !== liveUpdateThumbnailIcon || roundedArtwork !== liveUpdateRoundedArtwork
                liveUpdateThumbnailIcon = thumbnailIcon
                liveUpdateRoundedArtwork = roundedArtwork
                if (changed && player.currentMediaItem != null &&
                    (player.shouldBePlaying || (hasLiveUpdatePlayedInSession && !isLiveUpdateDismissedWhilePaused))
                ) {
                    updateLiveUpdateNotification(force = true)
                }
            }
        }
    }

    private fun buildLiveUpdateNotification(
        isPlaying: Boolean,
        durationMs: Long,
        positionMs: Long
    ): Notification? {
        if (player.currentMediaItem == null) return null

        val mediaMetadata = player.mediaMetadata
        val artworkUri = mediaMetadata.artworkUri
        if (artworkUri == null) {
            if (bitmapProvider.lastUri != null) {
                bitmapProvider.load(null) {
                    maybeShowSongCoverInLockScreen()
                }
            }
        } else if (artworkUri != liveUpdateArtworkUri) {
            if (artworkUri == bitmapProvider.lastBitmapUri && bitmapProvider.lastBitmap != null) {
                maybeShowSongCoverInLockScreen()
                updateLiveUpdateArtwork(artworkUri, bitmapProvider.lastBitmap)
            } else if (artworkUri != bitmapProvider.lastUri) {
                bitmapProvider.load(artworkUri) {
                    maybeShowSongCoverInLockScreen()
                    if (artworkUri == player.mediaMetadata.artworkUri) {
                        updateLiveUpdateArtwork(artworkUri, bitmapProvider.lastBitmap)
                    }
                }
            }
        }
        val sleepTimerText = timerJob?.millisLeft?.value?.takeIf { it > 0L }?.let { millisLeft ->
            "Sleep timer: ${DateUtils.formatElapsedTime(millisLeft / 1000).removePrefix("0")}"
        }
        val includeTransportActions = shouldUseLiveUpdateAsPrimaryNotification()

        return LiveUpdateHelper.buildPlaybackLiveUpdate(
            context = applicationContext,
            channelId = LiveUpdateNotificationChannelId,
            title = mediaMetadata.title,
            artist = mediaMetadata.artist,
            subText = sleepTimerText,
            positionMs = positionMs,
            durationMs = durationMs,
            pillStyle = liveUpdatePillStyle,
            iconStyle = liveUpdateIconStyle,
            animationStep = liveUpdateAnimationStep,
            isPlaying = isPlaying,
            artwork = liveUpdateRoundedArtwork ?: liveUpdateArtworkBitmap,
            thumbnailIcon = liveUpdateThumbnailIcon,
            accentColor = LiveUpdateHelper.PILL_BACKGROUND_COLOR,
            contentIntent = activityPendingIntent<MainActivity>(
                requestCode = LiveUpdateNotificationId,
                flags = PendingIntent.FLAG_UPDATE_CURRENT
            ) {
                putExtra("expandPlayerBottomSheet", true)
            },
            previousIntent = if (includeTransportActions) Action.previous.pendingIntent else null,
            playPauseIntent = if (isPlaying) Action.pause.pendingIntent else Action.play.pendingIntent,
            nextIntent = if (includeTransportActions) Action.next.pendingIntent else null,
            dismissIntent = Action.dismissLiveUpdate.pendingIntent,
            deleteIntent = Action.dismissLiveUpdate.pendingIntent
        )
    }

    private fun updateLiveUpdateNotification(
        force: Boolean = false,
        promoteToForeground: Boolean = false
    ): Boolean {
        if (!isAtLeastAndroid16 || !isLiveUpdatesEnabled) {
            cancelLiveUpdateNotification()
            return false
        }

        val currentMediaItem = player.currentMediaItem
        if (currentMediaItem == null) {
            hasLiveUpdatePlayedInSession = false
            isLiveUpdateDismissedWhilePaused = false
            cancelLiveUpdateNotification()
            return false
        }

        val isPlaying = player.shouldBePlaying
        if (isPlaying) {
            hasLiveUpdatePlayedInSession = true
            isLiveUpdateDismissedWhilePaused = false
            handler.removeCallbacks(liveUpdatePausedTimeoutRunnable)
        } else {
            val canShowPaused = hasLiveUpdatePlayedInSession &&
                !isLiveUpdateDismissedWhilePaused &&
                player.playbackState != Player.STATE_IDLE &&
                player.playbackState != Player.STATE_ENDED
            if (!canShowPaused) {
                cancelLiveUpdateNotification()
                return false
            }
        }

        if (!LiveUpdateHelper.canPostPromotedNotifications(this)) {
            cancelLiveUpdateNotification()
            return false
        }

        val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val ringStep = LiveUpdateHelper.computeProgressRingStep(positionMs, durationMs)
        val percent = LiveUpdateHelper.computeProgressPercent(positionMs, durationMs) ?: 255
        val progressKey = (ringStep shl 8) or percent
        val mediaId = currentMediaItem.mediaId

        if (!force &&
            !promoteToForeground &&
            mediaId == lastLiveUpdateMediaId &&
            progressKey == lastLiveUpdateProgressKey &&
            isPlaying == lastLiveUpdateIsPlaying
        ) {
            if (isPlaying) {
                scheduleLiveUpdateTick(durationMs)
            }
            return true
        }

        lastLiveUpdateMediaId = mediaId
        lastLiveUpdateProgressKey = progressKey
        lastLiveUpdateIsPlaying = isPlaying

        val liveNotification = buildLiveUpdateNotification(
            isPlaying = isPlaying,
            durationMs = durationMs,
            positionMs = positionMs
        ) ?: return false

        if (promoteToForeground) {
            val wasStarted = isNotificationStarted
            isNotificationStarted = true
            foregroundNotificationId = LiveUpdateNotificationId
            startForegroundService(this@PlayerService, intent<PlayerService>())
            startForeground(LiveUpdateNotificationId, liveNotification)
            makeInvincible(false)
            if (!wasStarted) {
                sendOpenEqualizerIntent()
            }
        } else {
            notificationManager?.notify(LiveUpdateNotificationId, liveNotification)
        }

        if (isPlaying) {
            scheduleLiveUpdateTick(durationMs)
        } else {
            handler.removeCallbacks(liveUpdateTickRunnable)
            handler.removeCallbacks(liveUpdatePausedTimeoutRunnable)
            handler.postDelayed(liveUpdatePausedTimeoutRunnable, LiveUpdatePausedTimeoutMs)
        }
        return true
    }

    private fun scheduleLiveUpdateTick(durationMs: Long) {
        handler.removeCallbacks(liveUpdateTickRunnable)
        if (!player.isPlaying || !isScreenInteractive()) return

        val needsAnim = LiveUpdateHelper.needsAnimationTick(
            liveUpdatePillStyle,
            liveUpdateIconStyle
        ) || (durationMs <= 0L && (
            liveUpdatePillStyle == LiveUpdatePillStyle.RemainingTime ||
                liveUpdatePillStyle == LiveUpdatePillStyle.ProgressPercent
            ))

        val needsProgress = durationMs > 0L && LiveUpdateHelper.needsProgressTick(
            liveUpdatePillStyle,
            liveUpdateIconStyle
        )

        when {
            needsAnim -> handler.postDelayed(liveUpdateTickRunnable, LiveUpdateAnimationIntervalMs)
            needsProgress -> handler.postDelayed(liveUpdateTickRunnable, LiveUpdateProgressIntervalMs)
        }
    }

    private fun cancelLiveUpdateNotification() {
        handler.removeCallbacks(liveUpdateTickRunnable)
        handler.removeCallbacks(liveUpdatePausedTimeoutRunnable)
        liveUpdateAnimationStep = 0
        lastLiveUpdateMediaId = null
        lastLiveUpdateProgressKey = null
        lastLiveUpdateIsPlaying = null
        notificationManager?.cancel(LiveUpdateNotificationId)
    }

    private fun createNotificationChannel() {
        notificationManager = getSystemService()

        if (!isAtLeastAndroid8) return

        notificationManager?.run {
            if (getNotificationChannel(NotificationChannelId) == null) {
                createNotificationChannel(
                    NotificationChannel(
                        NotificationChannelId,
                        "Now playing",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setSound(null, null)
                        enableLights(false)
                        enableVibration(false)
                    }
                )
            }

            if (getNotificationChannel(SleepTimerNotificationChannelId) == null) {
                createNotificationChannel(
                    NotificationChannel(
                        SleepTimerNotificationChannelId,
                        "Sleep timer",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setSound(null, null)
                        enableLights(false)
                        enableVibration(false)
                    }
                )
            }

            if (isAtLeastAndroid16 && getNotificationChannel(LiveUpdateNotificationChannelId) == null) {
                createNotificationChannel(
                    NotificationChannel(
                        LiveUpdateNotificationChannelId,
                        "Live Updates",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        setSound(null, null)
                        enableLights(false)
                        enableVibration(false)
                    }
                )
            }
        }
    }

    private fun createCacheDataSource(): DataSource.Factory {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(16000)
            .setReadTimeoutMs(16000)
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(
                it.vfsfitvnm.innertube.models.Context.AndroidVr.client.userAgent
                    ?.let { userAgent -> mapOf("User-Agent" to userAgent) }
                    .orEmpty()
            )

        return CacheDataSource.Factory().setCache(cache).apply {
            setUpstreamDataSourceFactory(
                ChunkedDataSource.Factory(
                    upstreamFactory = httpDataSourceFactory,
                    chunkSize = StreamChunkLength
                )
            )
        }
    }

    private fun DataSpec.withStreamSource(source: StreamSource): DataSpec =
        withUri(source.uri).withRequestHeaders(
            httpRequestHeaders + (source.userAgent?.let { mapOf("User-Agent" to it) }
                ?: emptyMap())
        )

    private fun applyCachedFormatMetadata(videoId: String, itag: Int, contentLength: Long?) {
        runCatching {
            val mutations = ContentMetadataMutations().set(CacheMetaItagKey, itag.toLong())
            if (contentLength != null && contentLength > 0L) {
                mutations.set(CacheMetaContentLengthKey, contentLength)
            }
            cache.applyContentMetadataMutations(videoId, mutations)
        }
    }

    private fun formatMatchesCache(
        cachedItag: Int?,
        cachedContentLength: Long?,
        itag: Int,
        contentLength: Long?
    ): Boolean {
        if (cachedItag != null && cachedItag != itag) return false
        if (cachedContentLength != null && contentLength != null && cachedContentLength != contentLength) {
            return false
        }
        return true
    }

    private fun createDataSourceFactory(): DataSource.Factory {
        val chunkLength = StreamChunkLength

        return ResolvingDataSource.Factory(createCacheDataSource()) { dataSpec ->
            val videoId = dataSpec.key ?: error("A key must be set")

            val cacheMetadata = cache.getContentMetadata(videoId)
            val exoContentLength = ContentMetadata.getContentLength(cacheMetadata)
                .takeIf { it > 0L }
            val cachedItag = cacheMetadata.get(CacheMetaItagKey, -1L)
                .takeIf { it > 0L }
                ?.toInt()
            val cachedFormatLength = exoContentLength
                ?: cacheMetadata.get(CacheMetaContentLengthKey, -1L).takeIf { it > 0L }
            val hasExistingSpans = cache.getCachedSpans(videoId).isNotEmpty()

            val checkLength = if (exoContentLength != null && dataSpec.position < exoContentLength) {
                minOf(chunkLength, exoContentLength - dataSpec.position)
            } else {
                chunkLength
            }

            if (cache.isCached(videoId, dataSpec.position, checkLength)) {
                dataSpec
            } else {
                val cachedSource = getValidStreamSource(videoId)?.takeIf { source ->
                    if (!hasExistingSpans) {
                        true
                    } else if (formatMatchesCache(cachedItag, cachedFormatLength, source.itag, source.contentLength)) {
                        true
                    } else if (dataSpec.position == 0L) {
                        runCatching { cache.removeResource(videoId) }
                        applyCachedFormatMetadata(videoId, source.itag, source.contentLength)
                        true
                    } else {
                        removeStreamSource(videoId)
                        false
                    }
                }

                if (cachedSource != null) {
                    dataSpec.withStreamSource(cachedSource)
                } else {
                    val requestedQuality = audioQuality
                    val requestedCodec = audioCodec
                    val matchExistingFormat = hasExistingSpans && dataSpec.position > 0L
                    val urlResult = runBlocking(Dispatchers.IO) {
                        Innertube.player(
                            body = PlayerBody(videoId = videoId),
                            audioQuality = requestedQuality,
                            audioCodec = requestedCodec,
                            preferredItag = if (matchExistingFormat) cachedItag else null,
                            preferredContentLength = if (matchExistingFormat) cachedFormatLength else null
                        )
                    }?.mapCatching { (body, context, selectedFormat) ->
                        if (body.videoDetails?.videoId != videoId) {
                            throw VideoIdMismatchException()
                        }

                        when (val status = body.playabilityStatus?.status) {
                            "OK" -> (selectedFormat ?: body.streamingData?.bestAudioFormat(
                                requestedQuality,
                                requestedCodec
                            ))?.let { format ->
                                val mediaItem = runBlocking(Dispatchers.Main) {
                                    player.findNextMediaItemById(videoId)
                                }

                                if (mediaItem?.mediaMetadata?.extras?.getString("durationText") == null) {
                                    format.approxDurationMs?.div(1000)
                                        ?.let(DateUtils::formatElapsedTime)?.removePrefix("0")
                                        ?.let { durationText ->
                                            mediaItem?.mediaMetadata?.extras?.putString(
                                                "durationText",
                                                durationText
                                            )
                                            Database.updateDurationText(videoId, durationText)
                                        }
                                }

                                query {
                                    mediaItem?.let(Database::insert)

                                    Database.insert(
                                        it.vfsfitvnm.vimusic.models.Format(
                                            songId = videoId,
                                            itag = format.itag,
                                            mimeType = format.mimeType,
                                            bitrate = format.bitrate,
                                            loudnessDb = body.effectiveLoudnessDb(format),
                                            contentLength = format.contentLength,
                                            lastModified = format.lastModified
                                        )
                                    )
                                }

                                format.url?.let { url ->
                                    val expiresInSec =
                                        body.streamingData?.expiresInSeconds?.toLongOrNull() ?: 3600L
                                    val ttlSec = (expiresInSec - 300L).coerceAtLeast(60L)
                                    StreamSource(
                                        uri = url.toUri(),
                                        userAgent = context.client.userAgent,
                                        expiresAtMs = System.currentTimeMillis() + ttlSec * 1000L,
                                        itag = format.itag,
                                        contentLength = format.contentLength
                                    )
                                }
                            } ?: throw PlayableFormatNotFoundException()

                            "UNPLAYABLE" -> throw UnplayableException(body.playabilityStatus?.reason)
                            "LOGIN_REQUIRED" -> throw LoginRequiredException(body.playabilityStatus?.reason)
                            else -> throw PlaybackException(
                                body.playabilityStatus?.reason ?: status,
                                null,
                                PlaybackException.ERROR_CODE_REMOTE_ERROR
                            )
                        }
                    }

                    urlResult?.getOrThrow()?.let { source ->
                        val matchesCache = !hasExistingSpans || formatMatchesCache(
                            cachedItag = cachedItag,
                            cachedContentLength = cachedFormatLength,
                            itag = source.itag,
                            contentLength = source.contentLength
                        )
                        if (!matchesCache) {
                            // Never mix bytes from two different itags/containers under the same cache key.
                            runCatching { cache.removeResource(videoId) }
                            if (dataSpec.position > 0L) {
                                // Container header at position 0 was parsed from the old format; abort
                                // cleanly so onPlayerError immediately restarts from the clean cache.
                                throw StreamFormatMismatchException()
                            }
                        }

                        applyCachedFormatMetadata(videoId, source.itag, source.contentLength)
                        putStreamSource(videoId, source)
                        dataSpec.withStreamSource(source)
                    } ?: throw PlaybackException(
                        null,
                        urlResult?.exceptionOrNull(),
                        PlaybackException.ERROR_CODE_REMOTE_ERROR
                    )
                }
            }
        }
    }

    private fun createMediaSourceFactory(): MediaSource.Factory {
        return DefaultMediaSourceFactory(createDataSourceFactory(), createExtractorsFactory())
    }

    private fun createLoadControl(): LoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                30_000,
                120_000,
                1_500,
                3_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }

    private fun createExtractorsFactory(): ExtractorsFactory {
        return ExtractorsFactory {
            arrayOf(MatroskaExtractor(), FragmentedMp4Extractor(), Mp4Extractor())
        }
    }

    private fun createRendersFactory(): RenderersFactory {
        val audioSink = DefaultAudioSink.Builder()
            .setAudioCapabilities(AudioCapabilities.getCapabilities(this))
            .setEnableFloatOutput(true)
            .setEnableAudioTrackPlaybackParams(false)
            .setOffloadMode(DefaultAudioSink.OFFLOAD_MODE_DISABLED)
            .setAudioProcessorChain(
                DefaultAudioProcessorChain(
                    emptyArray(),
                    SilenceSkippingAudioProcessor(2_000_000, 20_000, 256),
                    SonicAudioProcessor()
                )
            )
            .build()

        return RenderersFactory { handler: Handler?, _, audioListener: AudioRendererEventListener?, _, _ ->
            arrayOf(
                MediaCodecAudioRenderer(
                    this,
                    MediaCodecSelector.DEFAULT,
                    handler,
                    audioListener,
                    audioSink
                )
            )
        }
    }

    inner class Binder : AndroidBinder() {
        val player: ExoPlayer
            get() = this@PlayerService.player

        val cache: Cache
            get() = this@PlayerService.cache

        val mediaSession
            get() = this@PlayerService.mediaSession

        val sleepTimerMillisLeft: StateFlow<Long?>?
            get() = timerJob?.millisLeft

        val activeLiveBlendPlaylistId: StateFlow<Long?>
            get() = _activeLiveBlendPlaylistId.asStateFlow()

        val liveBlendStatus: StateFlow<BlendLiveStatusDto?>
            get() = _liveBlendStatus.asStateFlow()

        fun startLiveBlendSession(room: BlendRoom) {
            startLiveBlendSessionInternal(room)
        }

        fun stopLiveBlendSession() {
            stopLiveBlendSessionInternal(clearRemote = true)
        }

        fun setMediaBrowserConnected(connected: Boolean) {
            handler.post {
                isMediaBrowserConnected = connected
                if (connected) {
                    updateMediaSessionMetadata()
                    updateMediaSessionQueue(player.currentTimeline)
                    updateMediaSessionPlaybackState()
                }
            }
        }

        fun setCarMediaClientConnected(connected: Boolean) {
            handler.post {
                if (isCarMediaClientConnected == connected) return@post
                isCarMediaClientConnected = connected
                refreshBlendDanceFloorArtwork(force = true)
            }
        }

        fun prepareOrLoadDefault() {
            loadDefaultQueue(playWhenReady = false)
        }

        fun playOrResumeDefault() {
            loadDefaultQueue(playWhenReady = true)
        }

        fun playFromSearchQuery(query: String?, playWhenReady: Boolean = true) {
            playFromSearchQueryInternal(query, playWhenReady)
        }

        private var radioJob: Job? = null

        var isLoadingRadio by mutableStateOf(false)
            private set

        fun setBitmapListener(listener: ((Bitmap?) -> Unit)?) {
            bitmapProvider.listener = listener
        }

        fun startSleepTimer(delayMillis: Long) {
            timerJob?.cancel()

            timerJob = coroutineScope.timer(delayMillis) {
                val notification = NotificationCompat
                    .Builder(this@PlayerService, SleepTimerNotificationChannelId)
                    .setContentTitle("Sleep timer ended")
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(true)
                    .setSmallIcon(R.drawable.app_icon)
                    .build()

                notificationManager?.notify(SleepTimerNotificationId, notification)

                stopSelf()
                exitProcess(0)
            }
            if (player.shouldBePlaying) {
                updateLiveUpdateNotification(force = true)
            }
        }

        fun cancelSleepTimer() {
            timerJob?.cancel()
            timerJob = null
            if (player.shouldBePlaying) {
                updateLiveUpdateNotification(force = true)
            }
        }

        fun refreshLiveUpdate() {
            syncPlaybackNotifications(forceLiveUpdate = true)
        }

        fun setupRadio(endpoint: NavigationEndpoint.Endpoint.Watch?) =
            startRadio(endpoint = endpoint, justAdd = true)

        fun playRadio(endpoint: NavigationEndpoint.Endpoint.Watch?) =
            startRadio(endpoint = endpoint, justAdd = false)

        private fun startRadio(endpoint: NavigationEndpoint.Endpoint.Watch?, justAdd: Boolean) {
            radioJob?.cancel()
            radio = null
            YouTubeRadio(
                endpoint?.videoId,
                endpoint?.playlistId,
                endpoint?.playlistSetVideoId,
                endpoint?.params
            ).let {
                isLoadingRadio = true
                radioJob = coroutineScope.launch(Dispatchers.Main) {
                    if (justAdd) {
                        player.addMediaItems(it.process().drop(1))
                    } else {
                        player.forcePlayFromBeginning(it.process())
                    }
                    radio = it
                    isLoadingRadio = false
                }
            }
        }

        fun stopRadio() {
            isLoadingRadio = false
            radioJob?.cancel()
            radio = null
        }
    }

    private inner class SessionCallback(private val player: Player) : MediaSession.Callback() {
        override fun onPrepare() = loadDefaultQueue(playWhenReady = false)
        override fun onPlay() = loadDefaultQueue(playWhenReady = true)
        override fun onPause() = player.pause()
        override fun onSkipToPrevious() = runCatching(player::forceSeekToPrevious).let { }
        override fun onSkipToNext() = runCatching(player::forceSeekToNext).let { }
        override fun onSeekTo(pos: Long) = player.seekTo(pos)
        override fun onStop() = player.pause()
        override fun onRewind() = player.seekToDefaultPosition()
        override fun onSkipToQueueItem(id: Long) = runCatching { player.seekToDefaultPosition(id.toInt()) }.let { }
        override fun onPrepareFromSearch(query: String?, extras: Bundle?) =
            playFromSearchQueryInternal(query, playWhenReady = false)
        override fun onPlayFromSearch(query: String?, extras: Bundle?) =
            playFromSearchQueryInternal(query, playWhenReady = true)
    }

    private class NotificationActionReceiver(
        private val player: Player,
        private val onDismissLiveUpdate: () -> Unit
    ) : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Action.pause.value -> player.pause()
                Action.play.value -> player.play()
                Action.next.value -> player.forceSeekToNext()
                Action.previous.value -> player.forceSeekToPrevious()
                Action.dismissLiveUpdate.value -> onDismissLiveUpdate()
            }
        }
    }

    class NotificationDismissReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            context.stopService(context.intent<PlayerService>())
        }
    }

    private data class StreamSource(
        val uri: Uri,
        val userAgent: String?,
        val expiresAtMs: Long,
        val itag: Int,
        val contentLength: Long?
    )

    @JvmInline
    private value class Action(val value: String) {
        context(Context)
        val pendingIntent: PendingIntent
            get() = PendingIntent.getBroadcast(
                this@Context,
                100,
                Intent(value).setPackage(packageName),
                PendingIntent.FLAG_UPDATE_CURRENT.or(if (isAtLeastAndroid6) PendingIntent.FLAG_IMMUTABLE else 0)
            )

        companion object {
            val pause = Action("it.vfsfitvnm.vimusic.pause")
            val play = Action("it.vfsfitvnm.vimusic.play")
            val next = Action("it.vfsfitvnm.vimusic.next")
            val previous = Action("it.vfsfitvnm.vimusic.previous")
            val dismissLiveUpdate = Action("it.vfsfitvnm.vimusic.dismiss_live_update")
        }
    }

    private companion object {
        const val NotificationId = 1001
        const val NotificationChannelId = "default_channel_id"

        const val SleepTimerNotificationId = 1002
        const val SleepTimerNotificationChannelId = "sleep_timer_channel_id"

        const val LiveUpdateNotificationId = 1003
        const val LiveUpdateNotificationChannelId = "live_updates_channel_id"
        const val LiveUpdateAnimationIntervalMs = 750L
        const val LiveUpdateProgressIntervalMs = 2_500L
        const val LiveUpdatePausedTimeoutMs = 120_000L
        const val DanceFloorArtworkFrameIntervalMs = 750L
        const val DanceFloorArtworkFrameStepSec = 0.42f

        const val StreamChunkLength = ChunkedDataSource.DEFAULT_CHUNK_SIZE
        const val CacheMetaItagKey = "vimusic_itag"
        const val CacheMetaContentLengthKey = "vimusic_len"
    }
}
