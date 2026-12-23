package it.vfsfitvnm.vimusic.car.contract

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Shared native Android Canvas renderer for the ViMusic Blend 3D Dance Floor.
 *
 * Supports both:
 *  - [drawWidescreenScene]: 30-60 fps articulated dancing for the fullscreen Android Auto Car Surface
 *    (`:car-dancefloor-surface`), respecting Android Auto's visible/safe inset rect.
 *  - [renderSquareCard]: 640x640 square artwork card for MediaSession / Play Store compliant mode.
 */
object AnimatedDanceFloorRenderer {
    private data class TonePair(val hex: Int, val shadow: Int)

    private val skinTones = mapOf(
        "porcelain" to TonePair(0xFFFCE0CE.toInt(), 0xFFE3B89E.toInt()),
        "peach" to TonePair(0xFFF9C7A8.toInt(), 0xFFD99E7B.toInt()),
        "warm" to TonePair(0xFFE8A87C.toInt(), 0xFFC48155.toInt()),
        "caramel" to TonePair(0xFFC68258.toInt(), 0xFF9B5D38.toInt()),
        "chestnut" to TonePair(0xFF93573A.toInt(), 0xFF6B3B24.toInt()),
        "espresso" to TonePair(0xFF633724.toInt(), 0xFF422214.toInt())
    )
    private val skinKeys = listOf("porcelain", "peach", "warm", "caramel", "chestnut", "espresso")

    private val hairColors = mapOf(
        "ink" to TonePair(0xFF2B211E.toInt(), 0xFF17110F.toInt()),
        "auburn" to TonePair(0xFF8A4424.toInt(), 0xFF5E2B14.toInt()),
        "terracotta" to TonePair(0xFFC84B31.toInt(), 0xFF932E19.toInt()),
        "gold" to TonePair(0xFFD9A441.toInt(), 0xFFA87922.toInt()),
        "cream" to TonePair(0xFFE8DED3.toInt(), 0xFFBFB2A3.toInt()),
        "cobalt" to TonePair(0xFF0051D5.toInt(), 0xFF003694.toInt())
    )
    private val hairColorKeys = listOf("ink", "auburn", "terracotta", "gold", "cream", "cobalt")

    private val topColors = mapOf(
        "terracotta" to TonePair(0xFFC84B31.toInt(), 0xFF8F2D18.toInt()),
        "cobalt" to TonePair(0xFF0051D5.toInt(), 0xFF003794.toInt()),
        "teal" to TonePair(0xFF00647D.toInt(), 0xFF004354.toInt()),
        "ochre" to TonePair(0xFFE0A100.toInt(), 0xFFA67500.toInt()),
        "charcoal" to TonePair(0xFF31302D.toInt(), 0xFF1C1C19.toInt()),
        "oat" to TonePair(0xFFE8DED3.toInt(), 0xFFC2B6A8.toInt())
    )
    private val topColorKeys = listOf("terracotta", "cobalt", "teal", "ochre", "charcoal", "oat")

    private val pantsColors = mapOf(
        "charcoal" to TonePair(0xFF31302D.toInt(), 0xFF1C1C19.toInt()),
        "denim" to TonePair(0xFF3D5A80.toInt(), 0xFF263B57.toInt()),
        "taupe" to TonePair(0xFF8C716B.toInt(), 0xFF634E49.toInt()),
        "olive" to TonePair(0xFF5D6650.toInt(), 0xFF3E4535.toInt()),
        "clay" to TonePair(0xFFA6331B.toInt(), 0xFF752110.toInt())
    )
    private val pantsColorKeys = listOf("charcoal", "denim", "taupe", "olive", "clay")

    private val shoeColors = mapOf(
        "white" to TonePair(0xFFF6F3EE.toInt(), 0xFFC9C3B9.toInt()),
        "black" to TonePair(0xFF262522.toInt(), 0xFF141311.toInt()),
        "red" to TonePair(0xFFC84B31.toInt(), 0xFF8F2D18.toInt()),
        "cobalt" to TonePair(0xFF0051D5.toInt(), 0xFF003794.toInt()),
        "gold" to TonePair(0xFFE0A100.toInt(), 0xFFA67500.toInt())
    )
    private val shoeColorKeys = listOf("white", "black", "red", "cobalt", "gold")

    private val headShapes = listOf("round", "oval", "square", "chubby")
    private val earStyles = listOf("none", "none", "hoops", "studs")
    private val hairStyles = listOf("wavy", "long", "bun", "curly", "spiky", "beanie", "cap")
    private val eyeStyles = listOf("classic", "happy", "wink", "glasses", "shades")
    private val mouthStyles = listOf("smile", "grin", "smirk", "oface", "beard")
    private val topStyles = listOf("tee", "hoodie", "jacket", "striped")
    private val sleeveStyles = listOf("short", "rolled", "long")
    private val armPoses = listOf("relaxed", "wave", "hype", "hips")
    private val pantsStyles = listOf("joggers", "shorts", "cargo", "slim")
    private val shoeStyles = listOf("sneakers", "hightops", "boots", "slides")
    private val danceStyles = listOf("groove", "disco", "shuffle", "robot", "hype", "headbang")

    data class DancerEntry(
        val id: String,
        val label: String,
        val avatar: AutoAvatarConfig,
        val isHost: Boolean,
        val tier: String // "hype" | "gentle" | "sulk"
    )

    private data class PartTransform(
        val dx: Float = 0f,
        val dy: Float = 0f,
        val rotDeg: Float = 0f,
        val scaleY: Float = 1f
    )

    private data class RigPose(
        val root: PartTransform = PartTransform(),
        val upper: PartTransform = PartTransform(),
        val head: PartTransform = PartTransform(),
        val armL: PartTransform = PartTransform(),
        val armR: PartTransform = PartTransform(),
        val legL: PartTransform = PartTransform(),
        val legR: PartTransform = PartTransform(),
        val shadowScaleX: Float = 1f,
        val shadowAlphaFactor: Float = 1f,
        val rootAlpha: Int = 255
    )

    private data class ArmAngles(
        val lOut: Float, val lIn: Float, val lHigh: Float, val lLow: Float, val lMid: Float,
        val rOut: Float, val rIn: Float, val rHigh: Float, val rLow: Float, val rMid: Float
    )

    private fun hashString(str: String): Long {
        var h = 2166136261L
        for (ch in str) {
            h = h xor ch.code.toLong()
            h = (h * 16777619L) and 0xFFFFFFFFL
        }
        return h
    }

    fun createDeterministicAvatar(name: String, seedOffset: Int = 0): AutoAvatarConfig {
        val h = hashString("${name.ifBlank { "Guest" }.lowercase()}:$seedOffset")
        fun <T> pick(list: List<T>, shift: Int): T = list[((h ushr shift) % list.size).toInt()]
        return AutoAvatarConfig(
            headShape = pick(headShapes, 0),
            skin = pick(skinKeys, 2),
            ears = pick(earStyles, 5),
            hairStyle = pick(hairStyles, 7),
            hairColor = pick(hairColorKeys, 10),
            eyes = pick(eyeStyles, 13),
            mouth = pick(mouthStyles, 16),
            topStyle = pick(topStyles, 19),
            topColor = pick(topColorKeys, 21),
            sleeve = pick(sleeveStyles, 24),
            armPose = pick(armPoses, 26),
            pantsStyle = pick(pantsStyles, 28),
            pantsColor = pick(pantsColorKeys, 3),
            shoeStyle = pick(shoeStyles, 9),
            shoeColor = pick(shoeColorKeys, 14),
            danceStyle = pick(danceStyles, 18)
        )
    }

    fun createRandomAvatar(random: kotlin.random.Random = kotlin.random.Random.Default): AutoAvatarConfig {
        val randomEars = listOf("none", "hoops", "studs")
        val randomHairStyles = listOf("wavy", "long", "bun", "curly", "spiky", "beanie", "cap", "bald")
        fun <T> pick(list: List<T>): T = list[random.nextInt(list.size)]
        return AutoAvatarConfig(
            headShape = pick(headShapes),
            skin = pick(skinKeys),
            ears = pick(randomEars),
            hairStyle = pick(randomHairStyles),
            hairColor = pick(hairColorKeys),
            eyes = pick(eyeStyles),
            mouth = pick(mouthStyles),
            topStyle = pick(topStyles),
            topColor = pick(topColorKeys),
            sleeve = pick(sleeveStyles),
            armPose = pick(armPoses),
            pantsStyle = pick(pantsStyles),
            pantsColor = pick(pantsColorKeys),
            shoeStyle = pick(shoeStyles),
            shoeColor = pick(shoeColorKeys),
            danceStyle = pick(danceStyles)
        )
    }

    fun buildRenderKey(
        state: AutoDanceFloorState,
        hasAlbumArt: Boolean = state.albumArt != null
    ): String {
        val membersSig = state.members.take(7).joinToString("|") { m ->
            "${m.clientId}:${m.displayName}:${m.currentVote}:${m.isOnline}:${m.avatar}"
        }
        return listOf(
            state.isLiveBlendActive,
            state.roomName,
            state.hostName,
            state.hostAvatar,
            state.cheerCount,
            state.skipCount,
            state.skipThreshold,
            state.onlineCount,
            state.trackTitle,
            hasAlbumArt,
            membersSig
        ).joinToString("#")
    }

    /**
     * Draws a full-bleed animated widescreen 3D Dance Floor onto an Android Auto Surface Canvas.
     *
     * The warm parchment background covers the entire [surfaceWidth] x [surfaceHeight] Surface,
     * while the 1280x720 virtual stage is scaled and centered inside [safeRect] so nothing
     * clips under Android Auto's ActionStrip or Coolwalk rails.
     */
    fun drawWidescreenScene(
        canvas: Canvas,
        surfaceWidth: Int,
        surfaceHeight: Int,
        safeRect: Rect?,
        state: AutoDanceFloorState,
        timeSec: Float
    ) {
        if (surfaceWidth <= 0 || surfaceHeight <= 0) return

        // 1. Full-bleed warm parchment background across entire Surface
        val fullBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                surfaceWidth * 0.5f,
                surfaceHeight * 0.30f,
                maxOf(surfaceWidth, surfaceHeight) * 0.78f,
                intArrayOf(
                    Color.parseColor("#FCF9F4"),
                    Color.parseColor("#F5F0E8"),
                    Color.parseColor("#E8E0D4")
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, surfaceWidth.toFloat(), surfaceHeight.toFloat(), fullBg)

        // Determine unobstructed drawing area
        val targetRect = if (safeRect != null && !safeRect.isEmpty &&
            safeRect.width() > 160 && safeRect.height() > 120
        ) {
            RectF(safeRect)
        } else {
            RectF(0f, 0f, surfaceWidth.toFloat(), surfaceHeight.toFloat())
        }

        // Virtual widescreen coordinate space: 1280 x 720
        val virtualW = 1280f
        val virtualH = 720f
        val padX = targetRect.width() * 0.025f
        val padY = targetRect.height() * 0.025f
        val availW = (targetRect.width() - padX * 2f).coerceAtLeast(100f)
        val availH = (targetRect.height() - padY * 2f).coerceAtLeast(100f)
        val scale = min(availW / virtualW, availH / virtualH)
        val offsetX = targetRect.left + (targetRect.width() - virtualW * scale) * 0.5f
        val offsetY = targetRect.top + (targetRect.height() - virtualH * scale) * 0.5f

        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)

        val roomName = state.roomName.ifBlank { "Live Blend" }
        val hostName = state.hostName.ifBlank { "Host" }
        val isPlaying = state.isPlaying
        val cheerCount = state.cheerCount
        val skipCount = state.skipCount
        val skipThreshold = state.skipThreshold.coerceAtLeast(1)

        // Subtle ambient beat spotlight pulse on background when playing
        if (isPlaying) {
            val beatPulse = 0.5f + 0.5f * sin(timeSec * 5.2f)
            val glowAlpha = (14 + (beatPulse * (if (cheerCount > 0) 26f else 12f))).toInt().coerceIn(0, 60)
            val spotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    if (cheerCount > 0) 310f else 640f,
                    300f,
                    440f,
                    Color.argb(glowAlpha, 200, 75, 49),
                    Color.argb(0, 200, 75, 49),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, virtualW, virtualH, spotPaint)
        }

        // Subtle rounded stage frame
        val frameBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#DDD5C9")
        }
        canvas.drawRoundRect(RectF(18f, 14f, 1262f, 706f), 30f, 30f, frameBorder)

        // 2. Top Header
        val dotPulse = if (isPlaying) (0.75f + 0.25f * sin(timeSec * 5.0f)) else 1f
        val liveDotColor = when {
            state.isLiveBlendActive && isPlaying -> Color.parseColor("#C84B31")
            state.isLiveBlendActive -> Color.parseColor("#8C716B")
            isPlaying -> Color.parseColor("#0051D5")
            else -> Color.parseColor("#8C716B")
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = liveDotColor
            alpha = (255 * dotPulse).toInt().coerceIn(130, 255)
        }
        canvas.drawCircle(58f, 58f, 11f, dotPaint)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1C1C19")
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("3D Dance Floor", 84f, 70f, titlePaint)

        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6E655E")
            textSize = 23f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val subtitle = if (state.isLiveBlendActive) {
            "$roomName · Live Blend"
        } else {
            "ViMusic · Solo Floor (Start a Live Blend to invite friends)"
        }
        val clippedSub = TextUtils.ellipsize(subtitle, subPaint, 840f, TextUtils.TruncateAt.END).toString()
        canvas.drawText(clippedSub, 84f, 104f, subPaint)

        // Top-right status badge: Live animated equalizer bars or PAUSED badge
        drawTopRightAudioStatus(canvas, isPlaying, timeSec)

        // 3. Zone Headers above risers
        val zoneLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 22f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.06f
        }
        zoneLabelPaint.color = Color.parseColor("#A6331B")
        canvas.drawText("CHEER STAGE", 248f, 166f, zoneLabelPaint)
        zoneLabelPaint.color = Color.parseColor("#58413C")
        canvas.drawText("DANCE FLOOR", 698f, 166f, zoneLabelPaint)
        zoneLabelPaint.color = Color.parseColor("#7D736C")
        canvas.drawText("SULK CORNER", 1094f, 166f, zoneLabelPaint)

        // 4. Three 3D Perspective Risers (generous widescreen proportions)
        // Left: Cheer / Hype Stage
        drawRiser(
            canvas = canvas,
            rect = RectF(52f, 412f, 444f, 510f),
            depth = 22f,
            topColorStart = Color.parseColor("#FDDBD4"),
            topColorEnd = Color.parseColor("#F4C4BA"),
            sideColor = Color.parseColor("#A6331B"),
            borderColor = Color.parseColor("#A6331B"),
            dashed = false,
            shadowColor = Color.argb(56, 166, 51, 27),
            radius = 26f
        )

        // Center: Main Dance Floor
        drawRiser(
            canvas = canvas,
            rect = RectF(470f, 428f, 926f, 522f),
            depth = 18f,
            topColorStart = Color.parseColor("#F7F4F0"),
            topColorEnd = Color.parseColor("#EAE4DC"),
            sideColor = Color.parseColor("#C7BEB3"),
            borderColor = Color.parseColor("#8C716B"),
            dashed = false,
            shadowColor = Color.argb(40, 90, 74, 65),
            radius = 26f
        )

        // Right: Sulk Corner
        drawRiser(
            canvas = canvas,
            rect = RectF(952f, 446f, 1230f, 532f),
            depth = 12f,
            topColorStart = Color.parseColor("#E9E5DF"),
            topColorEnd = Color.parseColor("#DFDBD4"),
            sideColor = Color.parseColor("#C8C2B8"),
            borderColor = Color.parseColor("#8C716B"),
            dashed = true,
            shadowColor = Color.argb(30, 80, 70, 65),
            radius = 24f
        )

        // 5. Assemble & Animate Dancers
        val dancers = resolveDancers(state.members, hostName, state.hostAvatar)
        val hypeDancers = dancers.filter { it.tier == "hype" }.take(3)
        val gentleDancers = dancers.filter { it.tier == "gentle" }.take(4)
        val sulkDancers = dancers.filter { it.tier == "sulk" }.take(2)

        drawWidescreenTierDancers(
            canvas = canvas,
            dancers = hypeDancers,
            zoneLeft = 66f,
            zoneRight = 430f,
            footY = 468f,
            nameY = 564f,
            tier = "hype",
            isPlaying = isPlaying,
            timeSec = timeSec
        )
        drawWidescreenTierDancers(
            canvas = canvas,
            dancers = gentleDancers,
            zoneLeft = 484f,
            zoneRight = 912f,
            footY = 482f,
            nameY = 564f,
            tier = "gentle",
            isPlaying = isPlaying,
            timeSec = timeSec
        )
        drawWidescreenTierDancers(
            canvas = canvas,
            dancers = sulkDancers,
            zoneLeft = 964f,
            zoneRight = 1218f,
            footY = 496f,
            nameY = 564f,
            tier = "sulk",
            isPlaying = isPlaying,
            timeSec = timeSec
        )

        // Subtle celebratory sparkles above Cheer Stage when hyped & playing
        if (isPlaying && hypeDancers.isNotEmpty()) {
            drawHypeSparkles(canvas, 78f, 418f, 195f, timeSec)
        }

        // 6. Bottom Now Playing + Crowd Bar
        val footerRect = RectF(44f, 590f, 1236f, 686f)
        canvas.drawRoundRect(footerRect, 24f, 24f, solidPaint(Color.parseColor("#EFEAE1")))
        canvas.drawRoundRect(
            footerRect,
            24f,
            24f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = Color.parseColor("#D8D0C4")
            }
        )

        var textStartX = 68f
        val art = state.albumArt
        if (art != null && !art.isRecycled) {
            val artRect = RectF(60f, 604f, 128f, 672f)
            canvas.save()
            val clipPath = Path().apply { addRoundRect(artRect, 14f, 14f, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            val srcSize = min(art.width, art.height)
            val sx = (art.width - srcSize) / 2
            val sy = (art.height - srcSize) / 2
            canvas.drawBitmap(
                art,
                Rect(sx, sy, sx + srcSize, sy + srcSize),
                artRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            canvas.restore()
            canvas.drawRoundRect(
                artRect,
                14f,
                14f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    color = Color.parseColor("#C7BEB3")
                }
            )
            textStartX = 148f
        }

        val trackPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1C1C19")
            textSize = 27f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5F5751")
            textSize = 21f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val maxTrackW = 735f - textStartX
        val cleanTrack = TextUtils.ellipsize(
            state.trackTitle.ifBlank { "Play a song on ViMusic" },
            trackPaint,
            maxTrackW,
            TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(cleanTrack, textStartX, 634f, trackPaint)

        val artistLine = state.trackArtist.ifBlank {
            if (state.isLiveBlendActive) "Live Blend room active" else "Ready to groove"
        }
        val cleanArtist = TextUtils.ellipsize(artistLine, artistPaint, maxTrackW, TextUtils.TruncateAt.END).toString()
        canvas.drawText(cleanArtist, textStartX, 666f, artistPaint)

        // Vote & Crowd pills on right side of footer
        val onlineTotal = maxOf(dancers.size, state.onlineCount)
        val cheerPillWidth = drawPill(
            canvas = canvas,
            x = 760f,
            y = 616f,
            text = "Cheer · $cheerCount",
            bgColor = if (cheerCount > 0) Color.parseColor("#C84B31") else Color.parseColor("#E3DDD3"),
            textColor = if (cheerCount > 0) Color.WHITE else Color.parseColor("#4A443F"),
            textSizePx = 21f,
            heightPx = 44f
        )
        drawPill(
            canvas = canvas,
            x = 760f + cheerPillWidth + 14f,
            y = 616f,
            text = "Skip · $skipCount/$skipThreshold",
            bgColor = if (skipCount > 0) Color.parseColor("#31302D") else Color.parseColor("#E3DDD3"),
            textColor = if (skipCount > 0) Color.WHITE else Color.parseColor("#4A443F"),
            textSizePx = 21f,
            heightPx = 44f
        )
        val crowdPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5F5751")
            textSize = 21f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("$onlineTotal on floor", 1212f, 646f, crowdPaint)

        canvas.restore()
    }

    /**
     * Renders the square MediaMetadata artwork card (used by Android Auto Media Now Playing,
     * Coolwalk split-screen Media Card alongside Google Maps, and Play Store compliant mode).
     */
    fun renderSquareCard(
        state: AutoDanceFloorState,
        sizePx: Int = 640,
        timeSec: Float = 0f
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val s = sizePx / 640f

        canvas.save()
        canvas.scale(s, s)

        val isPlaying = state.isPlaying
        val isLiveBlend = state.isLiveBlendActive
        val roomName = state.roomName.ifBlank { "Live Blend" }
        val hostName = state.hostName.ifBlank { "Host" }
        val cheerCount = state.cheerCount
        val skipCount = state.skipCount
        val skipThreshold = state.skipThreshold.coerceAtLeast(1)

        // 1. Warm Parchment Background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                320f, 180f, 460f,
                intArrayOf(
                    Color.parseColor("#FCF9F4"),
                    Color.parseColor("#F6F3EE"),
                    Color.parseColor("#ECE6DC")
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, 640f, 640f, bgPaint)

        // Subtle animated beat spotlight glow behind the dancers when playing
        if (isPlaying) {
            val beatPulse = 0.5f + 0.5f * sin(timeSec * 5.2f)
            val glowAlpha = (18 + (beatPulse * (if (cheerCount > 0 || !isLiveBlend) 28f else 14f))).toInt().coerceIn(0, 68)
            val spotX = if (isLiveBlend && cheerCount > 0) 170f else 320f
            val spotColor = if (isLiveBlend) {
                Color.argb(glowAlpha, 200, 75, 49)
            } else {
                Color.argb(glowAlpha, 200, 75, 49)
            }
            val spotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    spotX,
                    270f,
                    290f,
                    spotColor,
                    Color.argb(0, 200, 75, 49),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, 640f, 640f, spotPaint)
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#DED8CE")
        }
        canvas.drawRoundRect(RectF(12f, 12f, 628f, 628f), 28f, 28f, borderPaint)

        // 2. Top Header
        val dotPulse = if (isPlaying) (0.72f + 0.28f * sin(timeSec * 5.0f)) else 1f
        val liveDotColor = when {
            isLiveBlend && isPlaying -> Color.parseColor("#C84B31")
            isLiveBlend -> Color.parseColor("#8C716B")
            isPlaying -> Color.parseColor("#C84B31")
            else -> Color.parseColor("#8C716B")
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = liveDotColor
            alpha = (255 * dotPulse).toInt().coerceIn(130, 255)
        }
        canvas.drawCircle(44f, 52f, 8f, dotPaint)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1C1C19")
            textSize = 27f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("3D Dance Floor", 64f, 61f, titlePaint)

        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6E655E")
            textSize = 19f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val albumArt = state.albumArt
        val maxSubWidth = if (albumArt != null) 430f else 540f
        val rawSub = when {
            isLiveBlend -> "$roomName · Live Blend"
            isPlaying -> "Solo Floor · Dancing"
            else -> "Solo Floor · Paused"
        }
        val roomLabel = TextUtils.ellipsize(
            rawSub,
            subPaint,
            maxSubWidth,
            TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(roomLabel, 36f, 92f, subPaint)

        if (albumArt != null && !albumArt.isRecycled) {
            val artRect = RectF(528f, 28f, 608f, 108f)
            canvas.drawRoundRect(RectF(530f, 32f, 610f, 112f), 16f, 16f, solidPaint(Color.argb(42, 28, 28, 25)))
            canvas.save()
            val clipPath = Path().apply { addRoundRect(artRect, 16f, 16f, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            val srcSize = min(albumArt.width, albumArt.height)
            val sx = (albumArt.width - srcSize) / 2
            val sy = (albumArt.height - srcSize) / 2
            canvas.drawBitmap(
                albumArt,
                Rect(sx, sy, sx + srcSize, sy + srcSize),
                artRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            canvas.restore()
            canvas.drawRoundRect(
                artRect,
                16f,
                16f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2.5f
                    color = Color.parseColor("#C8BFB3")
                }
            )
        }

        val dancers = resolveDancers(state.members, hostName, state.hostAvatar)

        if (!isLiveBlend && dancers.size <= 1) {
            // Hero Solo Dance Floor layout: large centered dancer in upper-middle so it stays
            // prominently visible above Coolwalk's split-screen controls alongside Google Maps.
            val heroDancer = dancers.first()
            val heroTier = if (isPlaying) "gentle" else "gentle"
            val pose = computeRigPose(
                danceStyle = heroDancer.avatar.danceStyle,
                armPose = heroDancer.avatar.armPose,
                tier = heroTier,
                timeSec = timeSec,
                isPlaying = isPlaying
            )

            // Centered 3D perspective hero stage riser
            drawRiser(
                canvas = canvas,
                rect = RectF(118f, 368f, 522f, 456f),
                depth = 20f,
                topColorStart = if (isPlaying) Color.parseColor("#FDDBD4") else Color.parseColor("#F5F2EE"),
                topColorEnd = if (isPlaying) Color.parseColor("#F5C9BF") else Color.parseColor("#EAE5DD"),
                sideColor = if (isPlaying) Color.parseColor("#A6331B") else Color.parseColor("#C7BEB3"),
                borderColor = if (isPlaying) Color.parseColor("#A6331B") else Color.parseColor("#8C716B"),
                dashed = false,
                shadowColor = if (isPlaying) Color.argb(54, 166, 51, 27) else Color.argb(38, 90, 74, 65),
                radius = 44f
            )

            // Ambient sparkles around the hero stage when playing
            if (isPlaying) {
                drawHypeSparkles(canvas, 136f, 504f, 200f, timeSec)
            }

            // Ground shadow under hero avatar
            val avatarScale = 1.56f
            val cx = 320f
            val footY = 414f
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(
                    (54 * pose.shadowAlphaFactor).toInt().coerceIn(16, 86),
                    if (isPlaying) 140 else 28,
                    if (isPlaying) 44 else 28,
                    if (isPlaying) 24 else 25
                )
            }
            val shadowRx = 31f * avatarScale * pose.shadowScaleX
            val shadowRy = 8f * avatarScale
            canvas.drawOval(
                RectF(
                    cx + pose.root.dx * avatarScale - shadowRx,
                    footY - shadowRy,
                    cx + pose.root.dx * avatarScale + shadowRx,
                    footY + shadowRy
                ),
                shadowPaint
            )

            // Hero articulated 3D clay avatar
            canvas.save()
            canvas.translate(cx - 70f * avatarScale, footY - 182f * avatarScale)
            canvas.scale(avatarScale, avatarScale)
            drawArticulatedClayAvatar(canvas, heroDancer.avatar, pose)
            canvas.restore()

            // Nameplate just below stage
            val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1C1C19")
                textSize = 23f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(heroDancer.label, cx, 504f, namePaint)

            // Footer bar (cleanly visible in Full Now Playing)
            val footerRect = RectF(28f, 526f, 612f, 610f)
            canvas.drawRoundRect(footerRect, 20f, 20f, solidPaint(Color.parseColor("#EFEAE1")))
            canvas.drawRoundRect(
                footerRect,
                20f,
                20f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    color = Color.parseColor("#DBD4C9")
                }
            )

            // Equalizer pill + track title
            val badgeText = if (isPlaying) "LIVE" else "PAUSED"
            val badgeW = drawPill(
                canvas = canvas,
                x = 42f,
                y = 550f,
                text = badgeText,
                bgColor = if (isPlaying) Color.parseColor("#C84B31") else Color.parseColor("#D8D0C4"),
                textColor = if (isPlaying) Color.WHITE else Color.parseColor("#4A443F"),
                textSizePx = 16f,
                heightPx = 34f
            )

            val trackPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1C1C19")
                textSize = 21f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#6E655E")
                textSize = 16f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val textX = 42f + badgeW + 14f
            val maxTextW = (596f - textX).coerceAtLeast(120f)
            val cleanTrack = TextUtils.ellipsize(
                state.trackTitle.ifBlank { "Now Playing on ViMusic" },
                trackPaint,
                maxTextW,
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(cleanTrack, textX, 563f, trackPaint)

            val cleanArtist = TextUtils.ellipsize(
                state.trackArtist.ifBlank { "Start a Live Blend to invite friends" },
                artistPaint,
                maxTextW,
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(cleanArtist, textX, 591f, artistPaint)

            canvas.restore()
            return bitmap
        }

        // Full 3-zone Live Blend Dance Floor
        val zoneLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 16f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        zoneLabelPaint.color = Color.parseColor("#A6331B")
        canvas.drawText("CHEER STAGE", 142f, 154f, zoneLabelPaint)
        zoneLabelPaint.color = Color.parseColor("#6E655E")
        canvas.drawText("DANCE FLOOR", 364f, 154f, zoneLabelPaint)
        zoneLabelPaint.color = Color.parseColor("#7D736C")
        canvas.drawText("SULK", 544f, 154f, zoneLabelPaint)

        // 3. Risers
        drawRiser(
            canvas = canvas,
            rect = RectF(32f, 356f, 252f, 444f),
            depth = 18f,
            topColorStart = Color.parseColor("#FDDBD4"),
            topColorEnd = Color.parseColor("#F4C4BA"),
            sideColor = Color.parseColor("#A6331B"),
            borderColor = Color.parseColor("#A6331B"),
            dashed = false,
            shadowColor = Color.argb(52, 166, 51, 27),
            radius = 22f
        )
        drawRiser(
            canvas = canvas,
            rect = RectF(264f, 372f, 464f, 456f),
            depth = 14f,
            topColorStart = Color.parseColor("#F5F2EE"),
            topColorEnd = Color.parseColor("#EAE5DD"),
            sideColor = Color.parseColor("#C7BEB3"),
            borderColor = Color.parseColor("#8C716B"),
            dashed = false,
            shadowColor = Color.argb(38, 90, 74, 65),
            radius = 22f
        )
        drawRiser(
            canvas = canvas,
            rect = RectF(476f, 388f, 608f, 466f),
            depth = 10f,
            topColorStart = Color.parseColor("#E8E5E0"),
            topColorEnd = Color.parseColor("#DFDBD4"),
            sideColor = Color.parseColor("#C8C2B8"),
            borderColor = Color.parseColor("#8C716B"),
            dashed = true,
            shadowColor = Color.argb(28, 80, 70, 65),
            radius = 22f
        )

        // 4. Dancers
        val hypeDancers = dancers.filter { it.tier == "hype" }.take(3)
        drawSquareTierDancers(canvas, hypeDancers, 38f, 246f, 408f, "hype", isPlaying, timeSec)
        drawSquareTierDancers(canvas, dancers.filter { it.tier == "gentle" }.take(3), 270f, 458f, 420f, "gentle", isPlaying, timeSec)
        drawSquareTierDancers(canvas, dancers.filter { it.tier == "sulk" }.take(2), 480f, 604f, 434f, "sulk", isPlaying, timeSec)

        if (isPlaying && hypeDancers.isNotEmpty()) {
            drawHypeSparkles(canvas, 46f, 240f, 185f, timeSec)
        }

        // 5. Footer
        val footerRect = RectF(28f, 520f, 612f, 610f)
        canvas.drawRoundRect(footerRect, 20f, 20f, solidPaint(Color.parseColor("#EFEAE1")))
        canvas.drawRoundRect(
            footerRect,
            20f,
            20f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2f
                color = Color.parseColor("#DBD4C9")
            }
        )

        val onlineTotal = maxOf(dancers.size, state.onlineCount)
        drawPill(
            canvas = canvas,
            x = 42f,
            y = 532f,
            text = "Cheer · $cheerCount",
            bgColor = if (cheerCount > 0) Color.parseColor("#C84B31") else Color.parseColor("#E3DDD3"),
            textColor = if (cheerCount > 0) Color.WHITE else Color.parseColor("#4A443F"),
            textSizePx = 17f,
            heightPx = 34f
        )
        drawPill(
            canvas = canvas,
            x = 186f,
            y = 532f,
            text = "Skip · $skipCount/$skipThreshold",
            bgColor = if (skipCount > 0) Color.parseColor("#31302D") else Color.parseColor("#E3DDD3"),
            textColor = if (skipCount > 0) Color.WHITE else Color.parseColor("#4A443F"),
            textSizePx = 17f,
            heightPx = 34f
        )
        val crowdPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5F5751")
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("$onlineTotal on floor", 596f, 557f, crowdPaint)

        val trackPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1C1C19")
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cleanTrack = TextUtils.ellipsize(
            state.trackTitle.ifBlank { "Now Playing on ViMusic" },
            trackPaint,
            552f,
            TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(cleanTrack, 44f, 597f, trackPaint)

        canvas.restore()
        return bitmap
    }

    private fun drawTopRightAudioStatus(canvas: Canvas, isPlaying: Boolean, timeSec: Float) {
        if (isPlaying) {
            val pillRect = RectF(1070f, 36f, 1236f, 84f)
            canvas.drawRoundRect(pillRect, 24f, 24f, solidPaint(Color.parseColor("#FDDBD4")))
            canvas.drawRoundRect(
                pillRect,
                24f,
                24f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    color = Color.parseColor("#C84B31")
                }
            )
            // 4 animated equalizer bars
            val barPaint = solidPaint(Color.parseColor("#A6331B"))
            for (i in 0 until 4) {
                val h = 10f + 16f * (0.5f + 0.5f * sin(timeSec * (6.4f + i * 1.3f) + i * 1.1f))
                val bx = 1094f + i * 10f
                canvas.drawRoundRect(RectF(bx, 72f - h, bx + 6f, 72f), 3f, 3f, barPaint)
            }
            val lblPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#A6331B")
                textSize = 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText("LIVE", 1146f, 68f, lblPaint)
        } else {
            val pillRect = RectF(1090f, 36f, 1236f, 84f)
            canvas.drawRoundRect(pillRect, 24f, 24f, solidPaint(Color.parseColor("#E5E0D8")))
            val lblPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#5F5751")
                textSize = 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("PAUSED", 1163f, 68f, lblPaint)
        }
    }

    private fun drawHypeSparkles(
        canvas: Canvas,
        left: Float,
        right: Float,
        baseY: Float,
        timeSec: Float
    ) {
        val sparkPaint = solidPaint(Color.parseColor("#C84B31"))
        val count = 5
        for (i in 0 until count) {
            val t = ((timeSec * 0.65f + i * 0.21f) % 1f)
            val x = left + ((right - left) * ((i + 0.5f) / count)) + sin(timeSec * 2.5f + i * 2f) * 14f
            val y = baseY - t * 44f
            val alpha = (sin(t * PI).toFloat() * 190f).toInt().coerceIn(0, 200)
            val r = 3.5f + (i % 2) * 2f
            sparkPaint.alpha = alpha
            canvas.drawCircle(x, y, r, sparkPaint)
        }
    }

    fun resolveDancers(
        members: List<AutoDancerInfo>,
        hostName: String,
        hostAvatar: AutoAvatarConfig? = null
    ): List<DancerEntry> {
        val result = mutableListOf<DancerEntry>()
        var hasHost = false

        val sorted = members.sortedWith(
            compareByDescending<AutoDancerInfo> { it.isOnline }
                .thenByDescending { it.isHost }
                .thenByDescending { it.currentVote != null }
        )

        for (member in sorted.take(7)) {
            if (member.isHost) hasHost = true
            val avatar = when {
                member.isHost && hostAvatar != null -> hostAvatar
                member.hasCustomAvatar -> member.avatar
                else -> createDeterministicAvatar(member.displayName, 0)
            }
            val tier = when (member.currentVote) {
                "cheer" -> "hype"
                "skip" -> "sulk"
                else -> "gentle"
            }
            result.add(
                DancerEntry(
                    id = member.clientId,
                    label = member.displayName.take(12),
                    avatar = avatar,
                    isHost = member.isHost,
                    tier = tier
                )
            )
        }

        if (!hasHost) {
            result.add(
                0,
                DancerEntry(
                    id = "host",
                    label = hostName.take(12),
                    avatar = hostAvatar ?: createDeterministicAvatar(hostName, 0),
                    isHost = true,
                    tier = "gentle"
                )
            )
        }
        return result
    }

    /**
     * Renders a standalone live-animated 3D matte-clay avatar on a warm pedestal stage,
     * used by the in-app Host Avatar Customizer and Settings preview.
     */
    fun drawAvatarPreview(
        canvas: Canvas,
        width: Float,
        height: Float,
        avatar: AutoAvatarConfig,
        timeSec: Float,
        isPlaying: Boolean = true,
        showPedestal: Boolean = true
    ) {
        if (width <= 0f || height <= 0f) return

        val pose = computeRigPose(
            danceStyle = avatar.danceStyle,
            armPose = avatar.armPose,
            tier = "gentle",
            timeSec = timeSec,
            isPlaying = isPlaying
        )

        val cx = width * 0.5f
        val avatarScale = min(width / 150f, height / 210f) * 0.94f
        val footY = height * (if (showPedestal) 0.84f else 0.91f)

        if (showPedestal) {
            val pedW = 104f * avatarScale
            val pedH = 24f * avatarScale
            val pedRect = RectF(
                cx - pedW * 0.5f,
                footY - pedH * 0.42f,
                cx + pedW * 0.5f,
                footY + pedH * 0.58f
            )
            drawRiser(
                canvas = canvas,
                rect = pedRect,
                depth = 8f * avatarScale,
                topColorStart = 0xFFF7F4F0.toInt(),
                topColorEnd = 0xFFEAE4DC.toInt(),
                sideColor = 0xFFC7BEB3.toInt(),
                borderColor = 0xFF8C716B.toInt(),
                dashed = false,
                shadowColor = Color.argb(42, 90, 74, 65),
                radius = pedH * 0.5f
            )
        }

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                (48 * pose.shadowAlphaFactor).toInt().coerceIn(14, 80),
                28, 28, 25
            )
        }
        val shadowRx = 29f * avatarScale * pose.shadowScaleX
        val shadowRy = 7.5f * avatarScale
        canvas.drawOval(
            RectF(
                cx + pose.root.dx * avatarScale - shadowRx,
                footY - shadowRy,
                cx + pose.root.dx * avatarScale + shadowRx,
                footY + shadowRy
            ),
            shadowPaint
        )

        canvas.save()
        canvas.translate(cx - 70f * avatarScale, footY - 182f * avatarScale)
        canvas.scale(avatarScale, avatarScale)
        drawArticulatedClayAvatar(canvas, avatar, pose)
        canvas.restore()
    }

    private fun drawWidescreenTierDancers(
        canvas: Canvas,
        dancers: List<DancerEntry>,
        zoneLeft: Float,
        zoneRight: Float,
        footY: Float,
        nameY: Float,
        tier: String,
        isPlaying: Boolean,
        timeSec: Float
    ) {
        if (dancers.isEmpty()) return
        val zoneWidth = zoneRight - zoneLeft
        val count = dancers.size
        val avatarScale = when {
            count >= 4 -> 1.18f
            count == 3 -> 1.32f
            count == 2 -> 1.44f
            else -> 1.54f
        }
        val slotWidth = zoneWidth / count

        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = if (count >= 4) 22f else 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        dancers.forEachIndexed { idx, dancer ->
            val cx = zoneLeft + slotWidth * (idx + 0.5f)
            val liftY = when (tier) {
                "hype" -> -14f
                "sulk" -> 6f
                else -> 0f
            }
            val effectiveAvatar = when (tier) {
                "hype" -> dancer.avatar.copy(armPose = "hype", eyes = "happy")
                "sulk" -> dancer.avatar.copy(armPose = "relaxed", mouth = "smirk")
                else -> dancer.avatar
            }

            // Per-dancer phase offset so the crowd moves organically
            val phaseOffsetSec = idx * 0.19f + (hashString(dancer.id) % 5) * 0.07f
            val pose = computeRigPose(
                danceStyle = effectiveAvatar.danceStyle,
                armPose = effectiveAvatar.armPose,
                tier = tier,
                timeSec = timeSec + phaseOffsetSec,
                isPlaying = isPlaying
            )

            // Animated Ground Shadow
            val baseShadowAlpha = if (tier == "hype") 62 else 48
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (tier == "hype") Color.argb(
                    (baseShadowAlpha * pose.shadowAlphaFactor).toInt().coerceIn(14, 90),
                    166, 51, 27
                ) else Color.argb(
                    (baseShadowAlpha * pose.shadowAlphaFactor).toInt().coerceIn(14, 80),
                    28, 28, 25
                )
            }
            val shadowRx = (if (tier == "hype") 25f else 29f) * avatarScale * pose.shadowScaleX
            val shadowRy = 8f * avatarScale
            canvas.drawOval(
                RectF(
                    cx + pose.root.dx * avatarScale - shadowRx,
                    footY - shadowRy,
                    cx + pose.root.dx * avatarScale + shadowRx,
                    footY + shadowRy
                ),
                shadowPaint
            )

            // Draw articulated 3D matte-clay avatar
            canvas.save()
            canvas.translate(cx - 70f * avatarScale, footY - 182f * avatarScale + liftY)
            canvas.scale(avatarScale, avatarScale)
            drawArticulatedClayAvatar(canvas, effectiveAvatar, pose)
            canvas.restore()

            // Nameplate below riser edge
            namePaint.color = when {
                tier == "hype" -> Color.parseColor("#A6331B")
                dancer.isHost -> Color.parseColor("#1C1C19")
                else -> Color.parseColor("#3E3934")
            }
            val labelText = TextUtils.ellipsize(
                dancer.label,
                namePaint,
                (slotWidth + 16f).coerceAtLeast(80f),
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(labelText, cx, nameY, namePaint)
        }
    }

    private fun drawSquareTierDancers(
        canvas: Canvas,
        dancers: List<DancerEntry>,
        zoneLeft: Float,
        zoneRight: Float,
        footY: Float,
        tier: String,
        isPlaying: Boolean,
        timeSec: Float
    ) {
        if (dancers.isEmpty()) return
        val zoneWidth = zoneRight - zoneLeft
        val count = dancers.size
        val avatarScale = when {
            count >= 3 -> 0.86f
            count == 2 -> 0.98f
            else -> 1.10f
        }
        val slotWidth = zoneWidth / count

        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = if (count >= 3) 18f else 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        dancers.forEachIndexed { idx, dancer ->
            val cx = zoneLeft + slotWidth * (idx + 0.5f)
            val liftY = when (tier) {
                "hype" -> -14f
                "sulk" -> 6f
                else -> 0f
            }
            val effectiveAvatar = when (tier) {
                "hype" -> dancer.avatar.copy(armPose = "hype", eyes = "happy")
                "sulk" -> dancer.avatar.copy(armPose = "relaxed", mouth = "smirk")
                else -> dancer.avatar
            }
            val pose = computeRigPose(
                danceStyle = effectiveAvatar.danceStyle,
                armPose = effectiveAvatar.armPose,
                tier = tier,
                timeSec = timeSec + idx * 0.17f,
                isPlaying = isPlaying
            )

            val baseShadowAlpha = if (tier == "hype") 56 else 46
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (tier == "hype") Color.argb(
                    (baseShadowAlpha * pose.shadowAlphaFactor).toInt().coerceIn(14, 86),
                    166, 51, 27
                ) else Color.argb(
                    (baseShadowAlpha * pose.shadowAlphaFactor).toInt().coerceIn(14, 78),
                    28, 28, 25
                )
            }
            val shadowRx = (if (tier == "hype") 24f else 29f) * avatarScale * pose.shadowScaleX
            val shadowRy = 7.5f * avatarScale
            canvas.drawOval(
                RectF(
                    cx + pose.root.dx * avatarScale - shadowRx,
                    footY - shadowRy,
                    cx + pose.root.dx * avatarScale + shadowRx,
                    footY + shadowRy
                ),
                shadowPaint
            )

            canvas.save()
            canvas.translate(cx - 70f * avatarScale, footY - 182f * avatarScale + liftY)
            canvas.scale(avatarScale, avatarScale)
            drawArticulatedClayAvatar(canvas, effectiveAvatar, pose)
            canvas.restore()

            namePaint.color = when {
                tier == "hype" -> Color.parseColor("#A6331B")
                dancer.isHost -> Color.parseColor("#1C1C19")
                else -> Color.parseColor("#3E3934")
            }
            val labelText = TextUtils.ellipsize(
                dancer.label,
                namePaint,
                (slotWidth + 14f).coerceAtLeast(62f),
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(labelText, cx, 496f, namePaint)
        }
    }

    // -------------------------------------------------------------------------
    // Articulated Dance Choreography Engine (ported from blend-web/public/styles.css)
    // -------------------------------------------------------------------------

    private fun armAnglesFor(armPose: String): ArmAngles = when (armPose) {
        "wave" -> ArmAngles(
            lOut = 34f, lIn = -14f, lHigh = 132f, lLow = -16f, lMid = 78f,
            rOut = -24f, rIn = 24f, rHigh = -14f, rLow = 118f, rMid = 62f
        )
        "hype" -> ArmAngles(
            lOut = 22f, lIn = -24f, lHigh = 14f, lLow = -118f, lMid = -62f,
            rOut = -22f, rIn = 24f, rHigh = -14f, rLow = 118f, rMid = 62f
        )
        "hips" -> ArmAngles(
            lOut = 16f, lIn = -6f, lHigh = 26f, lLow = -8f, lMid = 18f,
            rOut = -16f, rIn = 6f, rHigh = -26f, rLow = 8f, rMid = -18f
        )
        else -> ArmAngles(
            lOut = 34f, lIn = -14f, lHigh = 132f, lLow = -16f, lMid = 78f,
            rOut = -34f, rIn = 14f, rHigh = -132f, rLow = 16f, rMid = -78f
        )
    }

    private fun smoothStep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /** Samples a cyclic keyframe track of (percent 0..1, value) with smooth ease-in-out. */
    private fun sampleTrack(p: Float, vararg pts: Pair<Float, Float>): Float {
        val x = ((p % 1f) + 1f) % 1f
        for (i in 0 until pts.size - 1) {
            val (t0, v0) = pts[i]
            val (t1, v1) = pts[i + 1]
            if (x in t0..t1) {
                val span = (t1 - t0).coerceAtLeast(0.0001f)
                return lerp(v0, v1, smoothStep((x - t0) / span))
            }
        }
        return pts.last().second
    }

    private fun computeRigPose(
        danceStyle: String,
        armPose: String,
        tier: String,
        timeSec: Float,
        isPlaying: Boolean
    ): RigPose {
        if (!isPlaying) {
            // Subtle idle breathing when paused
            val breath = sin(timeSec * 1.8f)
            return RigPose(
                upper = PartTransform(dy = breath * 1.2f),
                head = PartTransform(dy = breath * 1.0f, rotDeg = breath * 1.5f),
                rootAlpha = if (tier == "sulk") 224 else 255
            )
        }

        // Articulated Sulk Vibe (Skip vote)
        if (tier == "sulk") {
            val p = ((timeSec / 2.4f) % 1f + 1f) % 1f
            val tapP = ((timeSec / 1.5f) % 1f + 1f) % 1f
            val tapLift = sampleTrack(tapP, 0f to 0f, 0.70f to 0f, 0.82f to -3.5f, 0.90f to -3.5f, 1f to 0f)
            val tapRot = sampleTrack(tapP, 0f to 0f, 0.70f to 0f, 0.82f to -7f, 0.90f to -7f, 1f to 0f)
            return RigPose(
                root = PartTransform(dy = 3f),
                upper = PartTransform(
                    dy = sampleTrack(p, 0f to 3f, 0.5f to 5.5f, 1f to 3f),
                    rotDeg = sampleTrack(p, 0f to -3f, 0.5f to -5f, 1f to -3f)
                ),
                head = PartTransform(
                    dy = sampleTrack(p, 0f to 5f, 0.5f to 6.5f, 1f to 5f),
                    rotDeg = sampleTrack(p, 0f to -8f, 0.5f to 6f, 1f to -8f)
                ),
                armL = PartTransform(
                    dy = sampleTrack(p, 0f to 3f, 0.5f to 5f, 1f to 3f),
                    rotDeg = sampleTrack(p, 0f to -4f, 0.5f to -8f, 1f to -4f)
                ),
                armR = PartTransform(
                    dy = sampleTrack(p, 0f to 3f, 0.5f to 5f, 1f to 3f),
                    rotDeg = sampleTrack(p, 0f to 4f, 0.5f to 8f, 1f to 4f)
                ),
                legR = PartTransform(dy = tapLift, rotDeg = tapRot),
                shadowScaleX = 0.96f,
                shadowAlphaFactor = 0.75f,
                rootAlpha = 224
            )
        }

        val mult = if (tier == "hype") 0.72f else 1.0f
        val a = armAnglesFor(armPose)

        return when (danceStyle) {
            "disco" -> {
                val p = ((timeSec / (1.3f * mult)) % 1f + 1f) % 1f
                RigPose(
                    root = PartTransform(
                        dx = sampleTrack(p, 0f to 0f, 0.22f to -5f, 0.34f to -5f, 0.5f to 0f, 0.72f to 5f, 0.84f to 5f, 1f to 0f),
                        dy = sampleTrack(p, 0f to 3f, 0.22f to 0f, 0.34f to 0f, 0.5f to 3f, 0.72f to 0f, 0.84f to 0f, 1f to 3f)
                    ),
                    upper = PartTransform(
                        dy = sampleTrack(p, 0f to 2f, 0.22f to -1f, 0.34f to -1f, 0.5f to 2f, 0.72f to -1f, 0.84f to -1f, 1f to 2f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.22f to -9f, 0.34f to -9f, 0.5f to 0f, 0.72f to 9f, 0.84f to 9f, 1f to 0f)
                    ),
                    head = PartTransform(
                        dy = sampleTrack(p, 0f to 2f, 0.22f to -1f, 0.34f to -1f, 0.5f to 2f, 0.72f to -1f, 0.84f to -1f, 1f to 2f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.22f to 11f, 0.34f to 11f, 0.5f to 0f, 0.72f to -11f, 0.84f to -11f, 1f to 0f)
                    ),
                    armR = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.20f to -3f, 0.36f to -3f, 0.5f to 0f, 0.70f to 2f, 0.86f to 2f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.20f to a.rHigh, 0.36f to a.rHigh, 0.5f to 0f, 0.70f to a.rLow, 0.86f to a.rLow, 1f to 0f)
                    ),
                    armL = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.20f to 2f, 0.36f to 2f, 0.5f to 0f, 0.70f to -3f, 0.86f to -3f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.20f to a.lLow, 0.36f to a.lLow, 0.5f to 0f, 0.70f to a.lHigh, 0.86f to a.lHigh, 1f to 0f)
                    ),
                    legL = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.22f to -5f, 0.34f to -5f, 0.5f to 0f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.22f to 17f, 0.34f to 17f, 0.5f to 0f, 1f to 0f)
                    ),
                    legR = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.5f to 0f, 0.72f to -5f, 0.84f to -5f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.5f to 0f, 0.72f to -17f, 0.84f to -17f, 1f to 0f)
                    ),
                    shadowScaleX = 0.96f + 0.04f * cos(p * 4f * PI.toFloat())
                )
            }

            "shuffle" -> {
                val p = ((timeSec / (0.68f * mult)) % 1f + 1f) % 1f
                RigPose(
                    root = PartTransform(
                        dy = sampleTrack(p, 0f to 3f, 0.25f to -2f, 0.5f to 3f, 0.75f to -2f, 1f to 3f)
                    ),
                    upper = PartTransform(
                        dy = 1f,
                        rotDeg = sampleTrack(p, 0f to -5f, 0.5f to 5f, 1f to -5f)
                    ),
                    head = PartTransform(
                        dy = sampleTrack(p, 0f to 2.5f, 0.25f to -1f, 0.5f to 2.5f, 0.75f to -1f, 1f to 2.5f),
                        rotDeg = sampleTrack(p, 0f to 5f, 0.25f to 0f, 0.5f to -5f, 0.75f to 0f, 1f to 5f)
                    ),
                    armL = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.5f to -2f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to a.lIn, 0.5f to a.lOut, 1f to a.lIn)
                    ),
                    armR = PartTransform(
                        dy = sampleTrack(p, 0f to -2f, 0.5f to 0f, 1f to -2f),
                        rotDeg = sampleTrack(p, 0f to a.rOut, 0.5f to a.rIn, 1f to a.rOut)
                    ),
                    legL = PartTransform(
                        dy = sampleTrack(p, 0f to -8f, 0.5f to 1f, 1f to -8f),
                        rotDeg = sampleTrack(p, 0f to 22f, 0.5f to -14f, 1f to 22f)
                    ),
                    legR = PartTransform(
                        dy = sampleTrack(p, 0f to 1f, 0.5f to -8f, 1f to 1f),
                        rotDeg = sampleTrack(p, 0f to -14f, 0.5f to -22f, 1f to -14f)
                    ),
                    shadowScaleX = 0.92f + 0.08f * abs(sin(p * 2f * PI.toFloat()))
                )
            }

            "robot" -> {
                val p = ((timeSec / (1.6f * mult)) % 1f + 1f) % 1f
                RigPose(
                    root = PartTransform(
                        dx = sampleTrack(p, 0f to 0f, 0.20f to 0f, 0.25f to -4f, 0.45f to -4f, 0.50f to 0f, 0.70f to 0f, 0.75f to 4f, 0.95f to 4f, 1f to 0f)
                    ),
                    upper = PartTransform(
                        rotDeg = sampleTrack(p, 0f to 0f, 0.20f to 0f, 0.25f to -6f, 0.45f to -6f, 0.50f to 0f, 0.70f to 0f, 0.75f to 6f, 0.95f to 6f, 1f to 0f)
                    ),
                    head = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.45f to 0f, 0.50f to 4f, 0.70f to 4f, 0.75f to 0f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.20f to 0f, 0.25f to -16f, 0.45f to -16f, 0.50f to 0f, 0.70f to 0f, 0.75f to 16f, 0.95f to 16f, 1f to 0f)
                    ),
                    armL = PartTransform(
                        rotDeg = sampleTrack(p, 0f to a.lMid, 0.20f to a.lMid, 0.25f to a.lHigh, 0.45f to a.lHigh, 0.50f to a.lMid, 0.70f to a.lMid, 0.75f to 0f, 0.95f to 0f, 1f to a.lMid)
                    ),
                    armR = PartTransform(
                        rotDeg = sampleTrack(p, 0f to 0f, 0.20f to 0f, 0.25f to a.rMid, 0.45f to a.rMid, 0.50f to a.rHigh, 0.70f to a.rHigh, 0.75f to a.rMid, 0.95f to a.rMid, 1f to 0f)
                    ),
                    legL = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.20f to 0f, 0.25f to -6f, 0.45f to -6f, 0.50f to 0f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.20f to 0f, 0.25f to 6f, 0.45f to 6f, 0.50f to 0f, 1f to 0f)
                    ),
                    legR = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.70f to 0f, 0.75f to -6f, 0.95f to -6f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.70f to 0f, 0.75f to -6f, 0.95f to -6f, 1f to 0f)
                    )
                )
            }

            "hype" -> {
                val p = ((timeSec / (0.84f * mult)) % 1f + 1f) % 1f
                val jumpY = sampleTrack(p, 0f to 4f, 0.38f to -11f, 0.62f to 3f, 0.85f to -8f, 1f to 4f)
                val airborne = ((-jumpY).coerceAtLeast(0f) / 11f)
                RigPose(
                    root = PartTransform(
                        dy = jumpY,
                        scaleY = sampleTrack(p, 0f to 0.95f, 0.38f to 1.04f, 0.62f to 0.96f, 0.85f to 1.02f, 1f to 0.95f)
                    ),
                    upper = PartTransform(
                        dy = sampleTrack(p, 0f to 2f, 0.38f to -2f, 0.62f to 2f, 0.85f to -2f, 1f to 2f),
                        rotDeg = sampleTrack(p, 0f to -4f, 0.38f to 5f, 0.62f to 4f, 0.85f to -5f, 1f to -4f)
                    ),
                    head = PartTransform(
                        dy = sampleTrack(p, 0f to 3f, 0.38f to -3f, 0.62f to 3f, 0.85f to -3f, 1f to 3f),
                        rotDeg = sampleTrack(p, 0f to -6f, 0.38f to 7f, 0.62f to 6f, 0.85f to -7f, 1f to -6f)
                    ),
                    armL = PartTransform(
                        dy = sampleTrack(p, 0f to 2f, 0.38f to -3f, 0.62f to 2f, 0.85f to -3f, 1f to 2f),
                        rotDeg = sampleTrack(p, 0f to a.lMid, 0.38f to a.lHigh, 0.62f to a.lMid, 0.85f to a.lHigh, 1f to a.lMid)
                    ),
                    armR = PartTransform(
                        dy = sampleTrack(p, 0f to 2f, 0.38f to -3f, 0.62f to 2f, 0.85f to -3f, 1f to 2f),
                        rotDeg = sampleTrack(p, 0f to a.rMid, 0.38f to a.rHigh, 0.62f to a.rMid, 0.85f to a.rHigh, 1f to a.rMid)
                    ),
                    legL = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.38f to -4f, 0.62f to 0f, 0.85f to -4f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 6f, 0.38f to 16f, 0.62f to 6f, 0.85f to 16f, 1f to 6f)
                    ),
                    legR = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.38f to -4f, 0.62f to 0f, 0.85f to -4f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to -6f, 0.38f to -16f, 0.62f to -6f, 0.85f to -16f, 1f to -6f)
                    ),
                    shadowScaleX = lerp(1.04f, 0.74f, airborne),
                    shadowAlphaFactor = lerp(1.0f, 0.50f, airborne)
                )
            }

            "headbang" -> {
                val p = ((timeSec / (0.72f * mult)) % 1f + 1f) % 1f
                RigPose(
                    root = PartTransform(dy = sampleTrack(p, 0f to 0f, 0.45f to 4f, 1f to 0f)),
                    upper = PartTransform(
                        dy = sampleTrack(p, 0f to -2f, 0.45f to 5f, 1f to -2f),
                        rotDeg = sampleTrack(p, 0f to -5f, 0.45f to 7f, 1f to -5f)
                    ),
                    head = PartTransform(
                        dy = sampleTrack(p, 0f to -3f, 0.45f to 8f, 1f to -3f),
                        rotDeg = sampleTrack(p, 0f to -14f, 0.45f to 18f, 1f to -14f)
                    ),
                    armL = PartTransform(
                        dy = sampleTrack(p, 0f to -2f, 0.45f to 3f, 1f to -2f),
                        rotDeg = sampleTrack(p, 0f to a.lIn, 0.45f to a.lOut, 1f to a.lIn)
                    ),
                    armR = PartTransform(
                        dy = sampleTrack(p, 0f to -2f, 0.45f to 3f, 1f to -2f),
                        rotDeg = sampleTrack(p, 0f to a.rIn, 0.45f to a.rOut, 1f to a.rIn)
                    ),
                    legL = PartTransform(rotDeg = sampleTrack(p, 0f to 6f, 0.45f to 9f, 1f to 6f)),
                    legR = PartTransform(
                        dy = sampleTrack(p, 0f to -7f, 0.42f to 0f, 0.62f to 0f, 1f to -7f),
                        rotDeg = sampleTrack(p, 0f to -12f, 0.42f to -6f, 0.62f to -6f, 1f to -12f)
                    )
                )
            }

            else -> {
                // Default: Two-Step ("groove")
                val p = ((timeSec / (1.1f * mult)) % 1f + 1f) % 1f
                RigPose(
                    root = PartTransform(
                        dx = sampleTrack(p, 0f to 0f, 0.25f to -4f, 0.5f to 0f, 0.75f to 4f, 1f to 0f),
                        dy = sampleTrack(p, 0f to 0f, 0.25f to 3f, 0.5f to 0f, 0.75f to 3f, 1f to 0f)
                    ),
                    upper = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.25f to 2f, 0.5f to 0f, 0.75f to 2f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.25f to 6f, 0.5f to 0f, 0.75f to -6f, 1f to 0f)
                    ),
                    head = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.25f to 3.5f, 0.5f to -1f, 0.75f to 3.5f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.25f to -8f, 0.5f to 0f, 0.75f to 8f, 1f to 0f)
                    ),
                    armL = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.25f to -2f, 0.5f to 0f, 0.75f to 1f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.25f to a.lOut, 0.5f to 0f, 0.75f to a.lIn, 1f to 0f)
                    ),
                    armR = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.25f to 1f, 0.5f to 0f, 0.75f to -2f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.25f to a.rIn, 0.5f to 0f, 0.75f to a.rOut, 1f to 0f)
                    ),
                    legL = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.25f to -5f, 0.5f to 0f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.25f to 15f, 0.5f to 0f, 1f to 0f)
                    ),
                    legR = PartTransform(
                        dy = sampleTrack(p, 0f to 0f, 0.5f to 0f, 0.75f to -5f, 1f to 0f),
                        rotDeg = sampleTrack(p, 0f to 0f, 0.5f to 0f, 0.75f to -15f, 1f to 0f)
                    ),
                    shadowScaleX = 0.96f + 0.04f * cos(p * 4f * PI.toFloat())
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Articulated Matte-Clay Avatar Drawing (140x200 coordinate space)
    // -------------------------------------------------------------------------

    private fun Canvas.applyPivotTransform(t: PartTransform, px: Float, py: Float) {
        translate(t.dx, t.dy)
        if (t.rotDeg != 0f) rotate(t.rotDeg, px, py)
        if (t.scaleY != 1f) scale(1f, t.scaleY, px, py)
    }

    private fun drawArticulatedClayAvatar(canvas: Canvas, avatar: AutoAvatarConfig, pose: RigPose) {
        val skin = skinTones[avatar.skin] ?: skinTones["peach"]!!
        val hair = hairColors[avatar.hairColor] ?: hairColors["ink"]!!
        val top = topColors[avatar.topColor] ?: topColors["terracotta"]!!
        val pants = pantsColors[avatar.pantsColor] ?: pantsColors["charcoal"]!!
        val shoe = shoeColors[avatar.shoeColor] ?: shoeColors["white"]!!

        val skinPaint = radialPaint(58f, 40f, 54f, skin)
        val hairPaint = radialPaint(58f, 30f, 62f, hair)
        val topPaint = linearPaint(44f, 79f, 96f, 135f, top)
        val pantsPaint = linearPaint(48f, 130f, 92f, 172f, pants)
        val shoePaint = linearPaint(46f, 164f, 46f, 182f, shoe)

        val saveLayerId = if (pose.rootAlpha < 255) {
            canvas.saveLayerAlpha(0f, -10f, 140f, 205f, pose.rootAlpha)
        } else {
            canvas.save()
        }

        // rig-root transform (origin 70, 180)
        canvas.applyPivotTransform(pose.root, 70f, 180f)

        // 1. Left & Right Legs + Shoes (articulated at hips 58,132 and 82,132)
        canvas.save()
        canvas.applyPivotTransform(pose.legL, 58f, 132f)
        drawLegSide(canvas, isLeft = true, avatar.pantsStyle, pants, pantsPaint, skinPaint)
        drawShoeSide(canvas, isLeft = true, avatar.shoeStyle, shoePaint, skinPaint)
        canvas.restore()

        canvas.save()
        canvas.applyPivotTransform(pose.legR, 82f, 132f)
        drawLegSide(canvas, isLeft = false, avatar.pantsStyle, pants, pantsPaint, skinPaint)
        drawShoeSide(canvas, isLeft = false, avatar.shoeStyle, shoePaint, skinPaint)
        canvas.restore()

        // 2. Upper Body group (origin 70, 130)
        canvas.save()
        canvas.applyPivotTransform(pose.upper, 70f, 130f)

        // 2a. Back hair (follows head transform at 70, 72)
        if (avatar.hairStyle == "long" || avatar.hairStyle == "wavy") {
            canvas.save()
            canvas.applyPivotTransform(pose.head, 70f, 72f)
            if (avatar.hairStyle == "long") {
                val path = Path().apply {
                    moveTo(40f, 36f)
                    cubicTo(33f, 52f, 32f, 78f, 38f, 92f)
                    lineTo(102f, 92f)
                    cubicTo(108f, 78f, 107f, 52f, 100f, 36f)
                    close()
                }
                canvas.drawPath(path, hairPaint)
            } else {
                val path = Path().apply {
                    moveTo(42f, 34f)
                    cubicTo(36f, 48f, 36f, 66f, 42f, 74f)
                    lineTo(98f, 74f)
                    cubicTo(104f, 66f, 104f, 48f, 98f, 34f)
                    close()
                }
                canvas.drawPath(path, hairPaint)
            }
            canvas.restore()
        }

        // 2b. Torso + Shoulder Caps
        canvas.drawCircle(45f, 90f, 7.5f, topPaint)
        canvas.drawCircle(95f, 90f, 7.5f, topPaint)
        canvas.drawRoundRect(RectF(44f, 79f, 96f, 135f), 18f, 18f, topPaint)
        when (avatar.topStyle) {
            "hoodie" -> {
                val neck = Path().apply {
                    moveTo(53f, 82f)
                    quadTo(70f, 92f, 87f, 82f)
                }
                canvas.drawPath(neck, strokePaint(top.shadow, 4f))
                val pocket = solidPaint(top.shadow).apply { alpha = 115 }
                canvas.drawRoundRect(RectF(53f, 110f, 87f, 126f), 6f, 6f, pocket)
                val lace = strokePaint(Color.parseColor("#F6F3EE"), 2.2f)
                canvas.drawLine(63f, 88f, 63f, 100f, lace)
                canvas.drawLine(77f, 88f, 77f, 100f, lace)
            }
            "jacket" -> {
                canvas.drawRoundRect(RectF(61f, 80f, 79f, 134f), 4f, 4f, solidPaint(Color.parseColor("#F6F3EE")))
                val seam = strokePaint(top.shadow, 2.5f)
                canvas.drawLine(61f, 82f, 61f, 134f, seam)
                canvas.drawLine(79f, 82f, 79f, 134f, seam)
            }
            "striped" -> {
                val stripe = solidPaint(Color.parseColor("#F6F3EE")).apply { alpha = 216 }
                canvas.drawRoundRect(RectF(44f, 94f, 96f, 100f), 2f, 2f, stripe)
                canvas.drawRoundRect(RectF(44f, 108f, 96f, 114f), 2f, 2f, stripe)
                canvas.drawRoundRect(RectF(44f, 122f, 96f, 128f), 2f, 2f, stripe)
            }
        }

        // 2c. Left & Right Arms (pivoted at 43,90 and 97,90)
        val sleevePaint = if (avatar.sleeve == "long") topPaint else skinPaint
        drawArmSide(
            canvas = canvas,
            isLeft = true,
            avatar = avatar,
            poseTransform = pose.armL,
            skin = skin,
            top = top,
            skinPaint = skinPaint,
            topPaint = topPaint,
            sleevePaint = sleevePaint
        )
        drawArmSide(
            canvas = canvas,
            isLeft = false,
            avatar = avatar,
            poseTransform = pose.armR,
            skin = skin,
            top = top,
            skinPaint = skinPaint,
            topPaint = topPaint,
            sleevePaint = sleevePaint
        )

        // 2d. Head Group (origin 70, 72)
        canvas.save()
        canvas.applyPivotTransform(pose.head, 70f, 72f)
        drawHeadGroup(canvas, avatar, skin, hair, skinPaint, hairPaint)
        canvas.restore()

        canvas.restore() // end upper
        canvas.restoreToCount(saveLayerId)
    }

    private fun drawLegSide(
        canvas: Canvas,
        isLeft: Boolean,
        pantsStyle: String,
        pants: TonePair,
        pantsPaint: Paint,
        skinPaint: Paint
    ) {
        val legWidth = when (pantsStyle) {
            "cargo" -> 18f
            "slim" -> 13f
            else -> 16f
        }
        val legX = (if (isLeft) 50f else 74f) + (16f - legWidth) / 2f
        if (pantsStyle == "shorts") {
            val shortX = if (isLeft) 49f else 73f
            val calfX = if (isLeft) 52f else 76f
            canvas.drawRoundRect(RectF(shortX, 126f, shortX + 18f, 152f), 7f, 7f, pantsPaint)
            canvas.drawRoundRect(RectF(calfX, 148f, calfX + 12f, 172f), 6f, 6f, skinPaint)
        } else {
            canvas.drawRoundRect(RectF(legX, 126f, legX + legWidth, 172f), 7f, 7f, pantsPaint)
            if (pantsStyle == "cargo") {
                val pocketPaint = solidPaint(pants.shadow)
                if (isLeft) {
                    canvas.drawRoundRect(RectF(legX - 2f, 144f, legX + 4f, 154f), 2f, 2f, pocketPaint)
                } else {
                    canvas.drawRoundRect(
                        RectF(legX + legWidth - 4f, 144f, legX + legWidth + 2f, 154f),
                        2f, 2f, pocketPaint
                    )
                }
            }
        }
    }

    private fun drawShoeSide(
        canvas: Canvas,
        isLeft: Boolean,
        shoeStyle: String,
        shoePaint: Paint,
        skinPaint: Paint
    ) {
        when (shoeStyle) {
            "boots" -> {
                val x = if (isLeft) 46f else 72f
                canvas.drawRoundRect(RectF(x, 164f, x + 22f, 182f), 6f, 6f, shoePaint)
                canvas.drawRoundRect(RectF(x - 1f, 178f, x + 23f, 183f), 2.5f, 2.5f, solidPaint(Color.parseColor("#1C1C19")))
            }
            "hightops" -> {
                val x = if (isLeft) 47f else 72f
                canvas.drawRoundRect(RectF(x, 165f, x + 21f, 181f), 6f, 6f, shoePaint)
                canvas.drawRoundRect(RectF(x - 1f, 177f, x + 22f, 182f), 2.5f, 2.5f, solidPaint(Color.parseColor("#F6F3EE")))
            }
            "slides" -> {
                val sx = if (isLeft) 48f else 74f
                val x = if (isLeft) 46f else 72f
                canvas.drawRoundRect(RectF(sx, 169f, sx + 18f, 180f), 5f, 5f, skinPaint)
                canvas.drawRoundRect(RectF(x, 171f, x + 22f, 178f), 3.5f, 3.5f, shoePaint)
            }
            else -> {
                val x = if (isLeft) 46f else 72f
                canvas.drawRoundRect(RectF(x, 169f, x + 22f, 182f), 6f, 6f, shoePaint)
                canvas.drawRoundRect(RectF(x - 1f, 178f, x + 23f, 182f), 2f, 2f, solidPaint(Color.parseColor("#E5E2DD")))
            }
        }
    }

    private fun drawArmSide(
        canvas: Canvas,
        isLeft: Boolean,
        avatar: AutoAvatarConfig,
        poseTransform: PartTransform,
        skin: TonePair,
        top: TonePair,
        skinPaint: Paint,
        topPaint: Paint,
        sleevePaint: Paint
    ) {
        val pivotX = if (isLeft) 43f else 97f
        val pivotY = 90f

        canvas.save()
        canvas.applyPivotTransform(poseTransform, pivotX, pivotY)

        fun drawSegment(x: Float, y: Float, height: Float, rot: Float, rx: Float, ry: Float, isUp: Boolean) {
            canvas.save()
            canvas.rotate(rot, rx, ry)
            canvas.drawRoundRect(RectF(x, y, x + 14f, y + height), 7f, 7f, sleevePaint)
            if (avatar.sleeve == "short") {
                val cy = if (isUp) 77f else 82f
                val ch = if (isUp) 19f else 17f
                canvas.drawRoundRect(RectF(x - 0.5f, cy, x + 14.5f, cy + ch), 7.5f, 7.5f, topPaint)
            } else if (avatar.sleeve == "rolled") {
                val cy = if (isUp) 69f else 82f
                val ch = if (isUp) 27f else 26f
                canvas.drawRoundRect(RectF(x - 0.5f, cy, x + 14.5f, cy + ch), 7.5f, 7.5f, topPaint)
            }
            canvas.restore()
        }

        when (avatar.armPose) {
            "wave" -> if (isLeft) {
                drawSegment(35f, 83f, 45f, 14f, 42f, 90f, isUp = false)
                canvas.drawCircle(34f, 123f, 7f, skinPaint)
            } else {
                drawSegment(91f, 48f, 49f, 26f, 98f, 90f, isUp = true)
                canvas.drawCircle(115f, 54f, 7f, skinPaint)
            }
            "hype" -> if (isLeft) {
                drawSegment(35f, 48f, 49f, -26f, 42f, 90f, isUp = true)
                canvas.drawCircle(25f, 54f, 7f, skinPaint)
            } else {
                drawSegment(91f, 48f, 49f, 26f, 98f, 90f, isUp = true)
                canvas.drawCircle(115f, 54f, 7f, skinPaint)
            }
            "hips" -> {
                val armStroke = strokePaint(if (avatar.sleeve == "long") top.hex else skin.hex, 13f)
                if (isLeft) {
                    val p = Path().apply { moveTo(44f, 90f); cubicTo(26f, 95f, 26f, 113f, 46f, 118f) }
                    canvas.drawPath(p, armStroke)
                    canvas.drawCircle(46f, 118f, 6.5f, skinPaint)
                } else {
                    val p = Path().apply { moveTo(96f, 90f); cubicTo(114f, 95f, 114f, 113f, 94f, 118f) }
                    canvas.drawPath(p, armStroke)
                    canvas.drawCircle(94f, 118f, 6.5f, skinPaint)
                }
            }
            else -> if (isLeft) {
                drawSegment(35f, 83f, 45f, 14f, 42f, 90f, isUp = false)
                canvas.drawCircle(34f, 123f, 7f, skinPaint)
            } else {
                drawSegment(91f, 83f, 45f, -14f, 98f, 90f, isUp = false)
                canvas.drawCircle(106f, 123f, 7f, skinPaint)
            }
        }

        canvas.restore()
    }

    private fun drawHeadGroup(
        canvas: Canvas,
        avatar: AutoAvatarConfig,
        skin: TonePair,
        hair: TonePair,
        skinPaint: Paint,
        hairPaint: Paint
    ) {
        canvas.drawRoundRect(RectF(63f, 68f, 77f, 84f), 5f, 5f, solidPaint(skin.shadow))
        canvas.drawCircle(44f, 52f, 6f, skinPaint)
        canvas.drawCircle(96f, 52f, 6f, skinPaint)

        if (avatar.ears == "hoops") {
            val hoop = strokePaint(Color.parseColor("#E0A100"), 1.8f)
            canvas.drawCircle(43f, 61f, 3.5f, hoop)
            canvas.drawCircle(97f, 61f, 3.5f, hoop)
        } else if (avatar.ears == "studs") {
            val stud = solidPaint(Color.parseColor("#E8DED3"))
            canvas.drawCircle(43f, 58f, 2.2f, stud)
            canvas.drawCircle(97f, 58f, 2.2f, stud)
        }

        val headRx = when (avatar.headShape) {
            "chubby" -> 28f
            "oval" -> 22f
            else -> 25f
        }
        val headRy = if (avatar.headShape == "oval") 28f else 25f
        val headCorner = if (avatar.headShape == "square") 14f else headRx
        canvas.drawRoundRect(
            RectF(70f - headRx, 50f - headRy, 70f + headRx, 50f + headRy),
            headCorner, headCorner, skinPaint
        )

        val blush = solidPaint(Color.parseColor("#E67A6B")).apply { alpha = 76 }
        canvas.drawOval(RectF(49f, 54.8f, 57f, 59.2f), blush)
        canvas.drawOval(RectF(83f, 54.8f, 91f, 59.2f), blush)

        val brow = strokePaint(Color.parseColor("#3E2A20"), 2.4f)
        canvas.drawLine(56f, 42f, 64f, 41.5f, brow)
        canvas.drawLine(76f, 41.5f, 84f, 42f, brow)

        val inkFill = solidPaint(Color.parseColor("#1C1C19"))
        val inkStroke = strokePaint(Color.parseColor("#1C1C19"), 2.4f)
        val whiteFill = solidPaint(Color.WHITE)

        when (avatar.eyes) {
            "happy" -> {
                canvas.drawPath(Path().apply { moveTo(56f, 50f); quadTo(60f, 45f, 64f, 50f) }, inkStroke)
                canvas.drawPath(Path().apply { moveTo(76f, 50f); quadTo(80f, 45f, 84f, 50f) }, inkStroke)
            }
            "wink" -> {
                canvas.drawOval(RectF(57.4f, 45.6f, 62.6f, 52.4f), inkFill)
                canvas.drawCircle(59f, 47.8f, 0.9f, whiteFill)
                canvas.drawPath(Path().apply { moveTo(76f, 50f); quadTo(80f, 46f, 84f, 50f) }, inkStroke)
            }
            "shades" -> {
                canvas.drawRoundRect(RectF(51f, 44f, 67f, 54f), 3f, 3f, inkFill)
                canvas.drawRoundRect(RectF(73f, 44f, 89f, 54f), 3f, 3f, inkFill)
                canvas.drawLine(67f, 48f, 73f, 48f, strokePaint(Color.parseColor("#1C1C19"), 2.2f))
                val shine = strokePaint(Color.WHITE, 1.3f).apply { alpha = 128 }
                canvas.drawLine(54f, 47f, 58f, 47f, shine)
                canvas.drawLine(76f, 47f, 80f, 47f, shine)
            }
            else -> {
                canvas.drawOval(RectF(57.4f, 45.6f, 62.6f, 52.4f), inkFill)
                canvas.drawOval(RectF(77.4f, 45.6f, 82.6f, 52.4f), inkFill)
                canvas.drawCircle(59f, 47.8f, 0.9f, whiteFill)
                canvas.drawCircle(79f, 47.8f, 0.9f, whiteFill)
                if (avatar.eyes == "glasses") {
                    val frame = strokePaint(Color.parseColor("#1C1C19"), 2f)
                    canvas.drawCircle(60f, 49f, 7.5f, frame)
                    canvas.drawCircle(80f, 49f, 7.5f, frame)
                    canvas.drawLine(67.5f, 49f, 72.5f, 49f, frame)
                }
            }
        }

        canvas.drawOval(RectF(67f, 52.6f, 73f, 57.4f), solidPaint(skin.shadow))

        val mouthStroke = strokePaint(Color.parseColor("#6B3B24"), 2.2f)
        when (avatar.mouth) {
            "grin" -> {
                val p = Path().apply { moveTo(62f, 62f); quadTo(70f, 70f, 78f, 62f); close() }
                canvas.drawPath(p, whiteFill)
                canvas.drawPath(p, strokePaint(Color.parseColor("#6B3B24"), 1.8f))
            }
            "smirk" -> canvas.drawPath(Path().apply { moveTo(64f, 64f); quadTo(72f, 65f, 78f, 61f) }, mouthStroke)
            "oface" -> canvas.drawOval(RectF(66.5f, 60.5f, 73.5f, 69.5f), solidPaint(Color.parseColor("#6B3B24")))
            "beard" -> {
                val beardPath = Path().apply {
                    moveTo(48f, 56f)
                    cubicTo(48f, 76f, 92f, 76f, 92f, 56f)
                    cubicTo(86f, 64f, 54f, 64f, 48f, 56f)
                    close()
                }
                canvas.drawPath(beardPath, Paint(hairPaint).apply { alpha = 230 })
                canvas.drawPath(
                    Path().apply { moveTo(64f, 63f); quadTo(70f, 67f, 76f, 63f) },
                    strokePaint(Color.parseColor("#FCE0CE"), 2f)
                )
            }
            else -> canvas.drawPath(Path().apply { moveTo(63f, 63f); quadTo(70f, 68f, 77f, 63f) }, mouthStroke)
        }

        // Front hair
        when (avatar.hairStyle) {
            "wavy" -> {
                val p = Path().apply {
                    moveTo(43f, 44f)
                    cubicTo(42f, 15f, 98f, 15f, 97f, 44f)
                    cubicTo(89f, 32f, 75f, 34f, 70f, 29f)
                    cubicTo(64f, 35f, 51f, 32f, 43f, 44f)
                    close()
                }
                canvas.drawPath(p, hairPaint)
            }
            "long" -> {
                val p = Path().apply {
                    moveTo(42f, 46f)
                    cubicTo(41f, 14f, 99f, 14f, 98f, 46f)
                    cubicTo(89f, 34f, 76f, 35f, 70f, 28f)
                    cubicTo(64f, 35f, 51f, 34f, 42f, 46f)
                    close()
                }
                canvas.drawPath(p, hairPaint)
            }
            "bun" -> {
                canvas.drawCircle(70f, 15f, 11f, hairPaint)
                val p = Path().apply {
                    moveTo(44f, 43f)
                    cubicTo(44f, 16f, 96f, 16f, 96f, 43f)
                    cubicTo(87f, 33f, 53f, 33f, 44f, 43f)
                    close()
                }
                canvas.drawPath(p, hairPaint)
            }
            "curly" -> {
                canvas.drawCircle(52f, 26f, 9f, hairPaint)
                canvas.drawCircle(63f, 20f, 10f, hairPaint)
                canvas.drawCircle(77f, 20f, 10f, hairPaint)
                canvas.drawCircle(88f, 26f, 9f, hairPaint)
                canvas.drawCircle(46f, 35f, 7f, hairPaint)
                canvas.drawCircle(94f, 35f, 7f, hairPaint)
            }
            "spiky" -> {
                val p = Path().apply {
                    moveTo(45f, 38f); lineTo(51f, 17f); lineTo(61f, 25f); lineTo(70f, 12f)
                    lineTo(79f, 25f); lineTo(89f, 17f); lineTo(95f, 38f)
                    cubicTo(85f, 31f, 55f, 31f, 45f, 38f); close()
                }
                canvas.drawPath(p, hairPaint)
            }
            "beanie" -> {
                val p = Path().apply {
                    moveTo(43f, 38f); cubicTo(44f, 14f, 96f, 14f, 97f, 38f); close()
                }
                canvas.drawPath(p, hairPaint)
                canvas.drawRoundRect(RectF(41f, 31f, 99f, 40f), 4.5f, 4.5f, solidPaint(hair.shadow))
            }
            "cap" -> {
                val p = Path().apply {
                    moveTo(44f, 36f); cubicTo(45f, 15f, 95f, 15f, 96f, 36f); close()
                }
                canvas.drawPath(p, hairPaint)
                val brim = Path().apply {
                    moveTo(42f, 34f); lineTo(103f, 34f)
                    cubicTo(106f, 34f, 106f, 39f, 96f, 39f)
                    lineTo(42f, 38f); close()
                }
                canvas.drawPath(brim, solidPaint(hair.shadow))
            }
        }
    }

    private fun drawRiser(
        canvas: Canvas,
        rect: RectF,
        depth: Float,
        topColorStart: Int,
        topColorEnd: Int,
        sideColor: Int,
        borderColor: Int,
        dashed: Boolean,
        shadowColor: Int,
        radius: Float
    ) {
        canvas.drawRoundRect(
            RectF(rect.left + 4f, rect.top + depth + 8f, rect.right + 4f, rect.bottom + depth + 10f),
            radius, radius, solidPaint(shadowColor)
        )
        canvas.drawRoundRect(
            RectF(rect.left, rect.top + depth, rect.right, rect.bottom + depth),
            radius, radius, solidPaint(sideColor)
        )
        val topPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                topColorStart, topColorEnd, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, topPaint)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = borderColor
            if (dashed) {
                pathEffect = DashPathEffect(floatArrayOf(12f, 9f), 0f)
            }
        }
        canvas.drawRoundRect(rect, radius, radius, stroke)
    }

    private fun drawPill(
        canvas: Canvas,
        x: Float,
        y: Float,
        text: String,
        bgColor: Int,
        textColor: Int,
        textSizePx: Float,
        heightPx: Float
    ): Float {
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = textSizePx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tw = textPaint.measureText(text)
        val padH = heightPx * 0.42f
        val width = tw + padH * 2f
        val rect = RectF(x, y, x + width, y + heightPx)
        canvas.drawRoundRect(rect, heightPx / 2f, heightPx / 2f, solidPaint(bgColor))
        val textY = y + heightPx * 0.5f - (textPaint.ascent() + textPaint.descent()) * 0.5f
        canvas.drawText(text, x + padH, textY, textPaint)
        return width
    }

    private fun radialPaint(cx: Float, cy: Float, r: Float, tone: TonePair): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(cx, cy, r, tone.hex, tone.shadow, Shader.TileMode.CLAMP)
        }

    private fun linearPaint(x0: Float, y0: Float, x1: Float, y1: Float, tone: TonePair): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(x0, y0, x1, y1, tone.hex, tone.shadow, Shader.TileMode.CLAMP)
        }

    private fun solidPaint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun strokePaint(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
}
