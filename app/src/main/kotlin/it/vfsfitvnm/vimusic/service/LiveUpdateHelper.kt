package it.vfsfitvnm.vimusic.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Bundle
import android.util.Log
import androidx.core.content.getSystemService
import it.vfsfitvnm.vimusic.R
import it.vfsfitvnm.vimusic.enums.LiveUpdatePillStyle
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid16
import java.lang.reflect.Constructor
import java.lang.reflect.Method

object LiveUpdateHelper {
    private const val TAG = "LiveUpdateHelper"

    const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    const val ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS =
        "android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS"
    const val EXTRA_APP_PACKAGE = "android.provider.extra.APP_PACKAGE"
    const val PROGRESS_MAX = 1000
    const val MAX_SHORT_CRITICAL_TEXT_LENGTH = 7

    private val whitespaceRegex = Regex("\\s+")

    private val setRequestPromotedOngoingMethod: Method? by lazy {
        runCatching {
            Notification.Builder::class.java.getMethod(
                "setRequestPromotedOngoing",
                Boolean::class.javaPrimitiveType
            )
        }.getOrNull()
    }

    private val setShortCriticalTextMethod: Method? by lazy {
        runCatching {
            Notification.Builder::class.java.getMethod(
                "setShortCriticalText",
                String::class.java
            )
        }.getOrNull()
    }

    private val canPostPromotedNotificationsMethod: Method? by lazy {
        runCatching {
            NotificationManager::class.java.getMethod("canPostPromotedNotifications")
        }.getOrNull()
    }

    private val hasPromotableCharacteristicsMethod: Method? by lazy {
        runCatching {
            Notification::class.java.getMethod("hasPromotableCharacteristics")
        }.getOrNull()
    }

    private class ProgressStyleReflection(
        val styleCtor: Constructor<*>,
        val segmentCtor: Constructor<*>,
        val addProgressSegment: Method,
        val setProgress: Method,
        val setProgressIndeterminate: Method,
        val setStyledByProgress: Method
    )

    private val progressStyleReflection: ProgressStyleReflection? by lazy {
        runCatching {
            val styleClass = Class.forName("android.app.Notification\$ProgressStyle")
            val segmentClass = Class.forName("android.app.Notification\$ProgressStyle\$Segment")
            ProgressStyleReflection(
                styleCtor = styleClass.getConstructor(),
                segmentCtor = segmentClass.getConstructor(Int::class.javaPrimitiveType),
                addProgressSegment = styleClass.getMethod("addProgressSegment", segmentClass),
                setProgress = styleClass.getMethod("setProgress", Int::class.javaPrimitiveType),
                setProgressIndeterminate = styleClass.getMethod(
                    "setProgressIndeterminate",
                    Boolean::class.javaPrimitiveType
                ),
                setStyledByProgress = styleClass.getMethod(
                    "setStyledByProgress",
                    Boolean::class.javaPrimitiveType
                )
            )
        }.getOrNull()
    }

    fun canPostPromotedNotifications(context: Context): Boolean {
        if (!isAtLeastAndroid16) return false
        val notificationManager = context.getSystemService<NotificationManager>() ?: return false
        return runCatching {
            canPostPromotedNotificationsMethod?.invoke(notificationManager) as? Boolean ?: false
        }.getOrDefault(false)
    }

    fun hasPromotableCharacteristics(notification: Notification): Boolean {
        if (!isAtLeastAndroid16) return false
        return runCatching {
            hasPromotableCharacteristicsMethod?.invoke(notification) as? Boolean ?: false
        }.getOrDefault(false)
    }

    fun createPromotionSettingsIntent(context: Context): Intent =
        Intent(ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
            putExtra(EXTRA_APP_PACKAGE, context.packageName)
        }

    fun formatShortCriticalText(title: CharSequence?): String {
        val cleaned = title?.toString()
            ?.trim()
            ?.replace(whitespaceRegex, " ")
            .orEmpty()

        if (cleaned.isEmpty()) return "Playing"
        if (cleaned.length <= MAX_SHORT_CRITICAL_TEXT_LENGTH) return cleaned

        val prefix = cleaned
            .substring(0, MAX_SHORT_CRITICAL_TEXT_LENGTH - 1)
            .trimEnd(' ', '-', ',', '.', '(', '[')

        return if (prefix.isEmpty()) {
            cleaned.substring(0, MAX_SHORT_CRITICAL_TEXT_LENGTH - 1) + "…"
        } else {
            "$prefix…"
        }
    }

    fun computeProgress(positionMs: Long, durationMs: Long): Int? {
        if (durationMs <= 0L) return null
        val clampedPosition = positionMs.coerceIn(0L, durationMs)
        return ((clampedPosition * PROGRESS_MAX) / durationMs)
            .toInt()
            .coerceIn(0, PROGRESS_MAX)
    }

    private fun createProgressStyle(progress: Int?): Notification.Style? {
        val refl = progressStyleReflection ?: return null
        return runCatching {
            val style = refl.styleCtor.newInstance()
            val segment = refl.segmentCtor.newInstance(PROGRESS_MAX)
            refl.addProgressSegment.invoke(style, segment)

            if (progress != null) {
                refl.setStyledByProgress.invoke(style, true)
                refl.setProgress.invoke(style, progress.coerceIn(0, PROGRESS_MAX))
            } else {
                refl.setProgressIndeterminate.invoke(style, true)
            }

            style as Notification.Style
        }.onFailure {
            Log.w(TAG, "Failed to build ProgressStyle for Live Update", it)
        }.getOrNull()
    }

    @SuppressLint("NewApi")
    fun buildPlaybackLiveUpdate(
        context: Context,
        channelId: String,
        title: CharSequence?,
        artist: CharSequence?,
        subText: CharSequence?,
        artwork: Bitmap?,
        positionMs: Long,
        durationMs: Long,
        pillStyle: LiveUpdatePillStyle,
        contentIntent: PendingIntent,
        prevIntent: PendingIntent,
        pauseIntent: PendingIntent,
        nextIntent: PendingIntent,
        nowMs: Long = System.currentTimeMillis()
    ): Notification {
        val safeTitle = title?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: "ViMusic"
        val safeArtist = artist?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: "Now playing"
        val progress = computeProgress(positionMs, durationMs)

        val builder = Notification.Builder(context, channelId)
            .setContentTitle(safeTitle)
            .setContentText(safeArtist)
            .setSmallIcon(R.drawable.app_icon)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setColorized(false)
            .setGroupSummary(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentIntent(contentIntent)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.play_skip_back),
                    "Previous",
                    prevIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.pause),
                    "Pause",
                    pauseIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.play_skip_forward),
                    "Next",
                    nextIntent
                ).build()
            )

        subText?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
            builder.setSubText(it)
        }

        if (artwork != null) {
            builder.setLargeIcon(artwork)
        }

        createProgressStyle(progress)?.let { style ->
            builder.setStyle(style)
        }

        when (pillStyle) {
            LiveUpdatePillStyle.Title -> {
                builder.setShowWhen(false)
                applyShortCriticalText(builder, formatShortCriticalText(safeTitle))
            }

            LiveUpdatePillStyle.RemainingTime -> {
                if (durationMs > 0L) {
                    val remainingMs = (durationMs - positionMs.coerceAtLeast(0L)).coerceAtLeast(1_000L)
                    builder
                        .setWhen(nowMs + remainingMs)
                        .setShowWhen(true)
                        .setUsesChronometer(true)
                        .setChronometerCountDown(true)
                } else {
                    builder.setShowWhen(false)
                    applyShortCriticalText(builder, formatShortCriticalText(safeTitle))
                }
            }

            LiveUpdatePillStyle.ElapsedTime -> {
                builder
                    .setWhen((nowMs - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L))
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(false)
            }

            LiveUpdatePillStyle.IconOnly -> {
                builder.setShowWhen(false)
                applyShortCriticalText(builder, "")
            }
        }

        builder.addExtras(
            Bundle().apply {
                putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            }
        )
        runCatching {
            setRequestPromotedOngoingMethod?.invoke(builder, true)
        }

        val notification = builder.build()
        if (isAtLeastAndroid16 && !hasPromotableCharacteristics(notification)) {
            Log.w(TAG, "Built Live Update notification does not report promotable characteristics")
        }
        return notification
    }

    private fun applyShortCriticalText(builder: Notification.Builder, text: String) {
        runCatching {
            setShortCriticalTextMethod?.invoke(builder, text)
        }.onFailure {
            Log.w(TAG, "Failed to set shortCriticalText on Live Update notification", it)
        }
    }
}
