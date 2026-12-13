package it.vfsfitvnm.vimusic.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Bundle
import android.util.Log
import androidx.core.content.getSystemService
import androidx.palette.graphics.Palette
import it.vfsfitvnm.vimusic.R
import it.vfsfitvnm.vimusic.enums.LiveUpdateIconStyle
import it.vfsfitvnm.vimusic.enums.LiveUpdatePillStyle
import it.vfsfitvnm.vimusic.utils.isAtLeastAndroid16
import java.lang.reflect.Method

object LiveUpdateHelper {
    private const val TAG = "LiveUpdateHelper"

    const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"
    const val ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS =
        "android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS"
    const val EXTRA_APP_PACKAGE = "android.provider.extra.APP_PACKAGE"

    const val MAX_SHORT_CRITICAL_TEXT_LENGTH = 5
    const val TICKER_WINDOW_LENGTH = 5
    const val PROGRESS_RING_STEPS = 24

    private val whitespaceRegex = Regex("\\s+")

    private val equalizerFrames = intArrayOf(
        R.drawable.live_eq_1,
        R.drawable.live_eq_2,
        R.drawable.live_eq_3,
        R.drawable.live_eq_4
    )

    private val waveformFrames = arrayOf(
        "·|·|·",
        "·|‖|·",
        "·‖|‖·",
        "·|‖|·"
    )

    private val progressRingIcons = arrayOfNulls<Icon>(PROGRESS_RING_STEPS + 1)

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

    fun needsAnimationTick(
        pillStyle: LiveUpdatePillStyle,
        iconStyle: LiveUpdateIconStyle
    ): Boolean =
        iconStyle == LiveUpdateIconStyle.Equalizer ||
            pillStyle == LiveUpdatePillStyle.Waveform ||
            pillStyle == LiveUpdatePillStyle.TitleTicker

    fun needsProgressTick(
        pillStyle: LiveUpdatePillStyle,
        iconStyle: LiveUpdateIconStyle
    ): Boolean =
        iconStyle == LiveUpdateIconStyle.ProgressRing ||
            pillStyle == LiveUpdatePillStyle.ProgressPercent

    fun computeProgressPercent(positionMs: Long, durationMs: Long): Int? {
        if (durationMs <= 0L) return null
        val clamped = positionMs.coerceIn(0L, durationMs)
        return ((clamped * 100L) / durationMs).toInt().coerceIn(0, 100)
    }

    fun computeProgressRingStep(positionMs: Long, durationMs: Long): Int {
        if (durationMs <= 0L) return 0
        val clamped = positionMs.coerceIn(0L, durationMs)
        return ((clamped * PROGRESS_RING_STEPS) / durationMs)
            .toInt()
            .coerceIn(0, PROGRESS_RING_STEPS)
    }

    fun formatShortCriticalText(title: CharSequence?): String {
        val cleaned = title?.toString()
            ?.trim()
            ?.replace(whitespaceRegex, " ")
            .orEmpty()

        if (cleaned.isEmpty()) return "Music"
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

    private fun positiveMod(value: Int, mod: Int): Int = ((value % mod) + mod) % mod

    fun formatTitleTicker(title: CharSequence?, step: Int): String {
        val cleaned = title?.toString()
            ?.trim()
            ?.replace(whitespaceRegex, " ")
            .orEmpty()

        if (cleaned.isEmpty()) return "Music"
        if (cleaned.length <= TICKER_WINDOW_LENGTH) return cleaned

        val loop = "$cleaned · "
        val start = positiveMod(step * 2, loop.length)
        val result = StringBuilder(TICKER_WINDOW_LENGTH)
        for (i in 0 until TICKER_WINDOW_LENGTH) {
            result.append(loop[(start + i) % loop.length])
        }
        return result.toString().trim().ifEmpty { formatShortCriticalText(cleaned) }
    }

    fun formatWaveformText(step: Int): String =
        waveformFrames[positiveMod(step, waveformFrames.size)]

    @SuppressLint("NewApi")
    fun createThumbnailIcon(source: Bitmap): Icon? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null

        val size = 72
        val minSide = minOf(source.width, source.height)
        val cropX = (source.width - minSide) / 2
        val cropY = (source.height - minSide) / 2

        val square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(square)
        val radius = size * 0.22f
        val clipPath = Path().apply {
            addRoundRect(
                RectF(0f, 0f, size.toFloat(), size.toFloat()),
                radius,
                radius,
                Path.Direction.CW
            )
        }
        canvas.clipPath(clipPath)
        canvas.drawBitmap(
            source,
            Rect(cropX, cropY, cropX + minSide, cropY + minSide),
            Rect(0, 0, size, size),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )

        val pixels = IntArray(size * size)
        square.getPixels(pixels, 0, size, 0, 0, size, size)

        val histogram = IntArray(256)
        val intensities = IntArray(pixels.size)
        var opaqueCount = 0
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a == 0) {
                intensities[i] = -1
                continue
            }
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = (77 * r + 150 * g + 29 * b) ushr 8
            val intensity = lum.coerceIn(0, 255)
            intensities[i] = intensity
            histogram[intensity]++
            opaqueCount++
        }

        var pLow = 0
        var pHigh = 255
        if (opaqueCount > 0) {
            val lowTarget = (opaqueCount * 8) / 100
            val highTarget = (opaqueCount * 92) / 100
            var acc = 0
            for (v in 0..255) {
                acc += histogram[v]
                if (acc >= lowTarget) {
                    pLow = v
                    break
                }
            }
            acc = 0
            for (v in 0..255) {
                acc += histogram[v]
                if (acc >= highTarget) {
                    pHigh = v
                    break
                }
            }
        }

        val spread = pHigh - pLow
        for (i in pixels.indices) {
            val intensity = intensities[i]
            if (intensity < 0) continue
            val origAlpha = (pixels[i] ushr 24) and 0xFF
            val mappedAlpha = if (spread < 16) {
                220
            } else {
                val t = ((intensity - pLow).toFloat() / spread.toFloat()).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                val boosted = (t * 0.25f + smooth * 0.75f).coerceIn(0f, 1f)
                (boosted * 255f).toInt().coerceIn(0, 255)
            }
            val finalAlpha = (origAlpha * mappedAlpha) / 255
            pixels[i] = (finalAlpha shl 24) or (pixels[i] and 0x00FFFFFF)
        }

        square.setPixels(pixels, 0, size, 0, 0, size, size)

        val borderStroke = 3f
        val halfStroke = borderStroke / 2f
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderStroke
            color = Color.argb(175, 255, 255, 255)
        }
        canvas.drawRoundRect(
            RectF(halfStroke, halfStroke, size - halfStroke, size - halfStroke),
            (radius - halfStroke).coerceAtLeast(0f),
            (radius - halfStroke).coerceAtLeast(0f),
            borderPaint
        )

        return Icon.createWithBitmap(square)
    }

    fun extractThumbnailColor(palette: Palette?): Int? {
        if (palette == null) return null
        val dominant = palette.dominantSwatch
        val chosen = if (dominant != null && dominant.hsl[1] >= 0.15f && dominant.hsl[2] in 0.15f..0.85f) {
            dominant
        } else {
            palette.vibrantSwatch
                ?: palette.darkVibrantSwatch
                ?: palette.lightVibrantSwatch
                ?: palette.mutedSwatch
                ?: dominant
        }
        return chosen?.rgb?.let { it or 0xFF000000.toInt() }
    }

    @SuppressLint("NewApi")
    private fun getProgressRingIcon(step: Int): Icon {
        val clamped = step.coerceIn(0, PROGRESS_RING_STEPS)
        progressRingIcons[clamped]?.let { return it }

        val size = 72
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val strokeWidth = 7f
        val inset = strokeWidth / 2f + 3f
        val bounds = RectF(inset, inset, size - inset, size - inset)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            color = Color.argb(85, 255, 255, 255)
        }
        canvas.drawOval(bounds, trackPaint)

        val sweep = (360f * clamped) / PROGRESS_RING_STEPS
        if (sweep > 0f) {
            val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth
                strokeCap = Paint.Cap.ROUND
                color = Color.WHITE
            }
            canvas.drawArc(bounds, -90f, sweep, false, progressPaint)
        }

        val playPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        val cx = size / 2f
        val cy = size / 2f
        val playPath = Path().apply {
            moveTo(cx - 7f, cy - 10f)
            lineTo(cx + 11f, cy)
            lineTo(cx - 7f, cy + 10f)
            close()
        }
        canvas.drawPath(playPath, playPaint)

        return Icon.createWithBitmap(bitmap).also {
            progressRingIcons[clamped] = it
        }
    }

    @SuppressLint("NewApi")
    fun buildPlaybackLiveUpdate(
        context: Context,
        channelId: String,
        title: CharSequence?,
        artist: CharSequence?,
        subText: CharSequence?,
        positionMs: Long,
        durationMs: Long,
        pillStyle: LiveUpdatePillStyle,
        iconStyle: LiveUpdateIconStyle,
        animationStep: Int,
        artwork: Bitmap? = null,
        thumbnailIcon: Icon? = null,
        accentColor: Int? = null,
        contentIntent: PendingIntent,
        nowMs: Long = System.currentTimeMillis()
    ): Notification {
        val safeTitle = title?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: "ViMusic"
        val safeArtist = artist?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: "Now playing"

        val builder = Notification.Builder(context, channelId)
            .setContentTitle(safeTitle)
            .setContentText(safeArtist)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setColorized(false)
            .setGroupSummary(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)

        accentColor?.let(builder::setColor)
        artwork?.takeIf { !it.isRecycled }?.let(builder::setLargeIcon)

        when (iconStyle) {
            LiveUpdateIconStyle.Thumbnail -> {
                if (thumbnailIcon != null) {
                    builder.setSmallIcon(thumbnailIcon)
                } else {
                    builder.setSmallIcon(R.drawable.musical_notes)
                }
            }

            LiveUpdateIconStyle.Equalizer -> {
                val frame = equalizerFrames[positiveMod(animationStep, equalizerFrames.size)]
                builder.setSmallIcon(frame)
            }

            LiveUpdateIconStyle.ProgressRing -> {
                val ringStep = computeProgressRingStep(positionMs, durationMs)
                builder.setSmallIcon(getProgressRingIcon(ringStep))
            }

            LiveUpdateIconStyle.MusicNote -> {
                builder.setSmallIcon(R.drawable.musical_notes)
            }

            LiveUpdateIconStyle.AppLogo -> {
                builder.setSmallIcon(R.drawable.app_icon)
            }
        }

        subText?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
            builder.setSubText(it)
        }

        when (pillStyle) {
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
                    applyShortCriticalText(builder, formatWaveformText(animationStep))
                }
            }

            LiveUpdatePillStyle.TitleTicker -> {
                builder.setShowWhen(false)
                applyShortCriticalText(builder, formatTitleTicker(safeTitle, animationStep))
            }

            LiveUpdatePillStyle.Waveform -> {
                builder.setShowWhen(false)
                applyShortCriticalText(builder, formatWaveformText(animationStep))
            }

            LiveUpdatePillStyle.ProgressPercent -> {
                builder.setShowWhen(false)
                val percent = computeProgressPercent(positionMs, durationMs)
                val text = if (percent != null) "$percent%" else formatWaveformText(animationStep)
                applyShortCriticalText(builder, text)
            }

            LiveUpdatePillStyle.ElapsedTime -> {
                builder
                    .setWhen((nowMs - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L))
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(false)
            }

            LiveUpdatePillStyle.Title -> {
                builder.setShowWhen(false)
                applyShortCriticalText(builder, formatShortCriticalText(safeTitle))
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
        builder.addExtras(
            Bundle().apply {
                putString(EXTRA_SHORT_CRITICAL_TEXT, text)
            }
        )
        runCatching {
            setShortCriticalTextMethod?.invoke(builder, text)
        }.onFailure {
            Log.w(TAG, "Failed to set shortCriticalText on Live Update notification", it)
        }
    }
}
