package it.vfsfitvnm.vimusic.blend

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.min

/**
 * Renders the ViMusic Blend 3D Dance Floor (Cheer stage, Main Dance Floor, Sulk Corner,
 * and every member's matte-clay avatar) into a square Bitmap for Android Auto's
 * Now Playing artwork slot (`MediaMetadata.METADATA_KEY_ART`).
 */
object BlendDanceFloorRenderer {
    private data class TonePair(val hex: Int, val shadow: Int)

    private val skinTones = mapOf(
        "porcelain" to TonePair(Color.parseColor("#FCE0CE"), Color.parseColor("#E3B89E")),
        "peach" to TonePair(Color.parseColor("#F9C7A8"), Color.parseColor("#D99E7B")),
        "warm" to TonePair(Color.parseColor("#E8A87C"), Color.parseColor("#C48155")),
        "caramel" to TonePair(Color.parseColor("#C68258"), Color.parseColor("#9B5D38")),
        "chestnut" to TonePair(Color.parseColor("#93573A"), Color.parseColor("#6B3B24")),
        "espresso" to TonePair(Color.parseColor("#633724"), Color.parseColor("#422214"))
    )
    private val skinKeys = listOf("porcelain", "peach", "warm", "caramel", "chestnut", "espresso")

    private val hairColors = mapOf(
        "ink" to TonePair(Color.parseColor("#2B211E"), Color.parseColor("#17110F")),
        "auburn" to TonePair(Color.parseColor("#8A4424"), Color.parseColor("#5E2B14")),
        "terracotta" to TonePair(Color.parseColor("#C84B31"), Color.parseColor("#932E19")),
        "gold" to TonePair(Color.parseColor("#D9A441"), Color.parseColor("#A87922")),
        "cream" to TonePair(Color.parseColor("#E8DED3"), Color.parseColor("#BFB2A3")),
        "cobalt" to TonePair(Color.parseColor("#0051D5"), Color.parseColor("#003694"))
    )
    private val hairColorKeys = listOf("ink", "auburn", "terracotta", "gold", "cream", "cobalt")

    private val topColors = mapOf(
        "terracotta" to TonePair(Color.parseColor("#C84B31"), Color.parseColor("#8F2D18")),
        "cobalt" to TonePair(Color.parseColor("#0051D5"), Color.parseColor("#003794")),
        "teal" to TonePair(Color.parseColor("#00647D"), Color.parseColor("#004354")),
        "ochre" to TonePair(Color.parseColor("#E0A100"), Color.parseColor("#A67500")),
        "charcoal" to TonePair(Color.parseColor("#31302D"), Color.parseColor("#1C1C19")),
        "oat" to TonePair(Color.parseColor("#E8DED3"), Color.parseColor("#C2B6A8"))
    )
    private val topColorKeys = listOf("terracotta", "cobalt", "teal", "ochre", "charcoal", "oat")

    private val pantsColors = mapOf(
        "charcoal" to TonePair(Color.parseColor("#31302D"), Color.parseColor("#1C1C19")),
        "denim" to TonePair(Color.parseColor("#3D5A80"), Color.parseColor("#263B57")),
        "taupe" to TonePair(Color.parseColor("#8C716B"), Color.parseColor("#634E49")),
        "olive" to TonePair(Color.parseColor("#5D6650"), Color.parseColor("#3E4535")),
        "clay" to TonePair(Color.parseColor("#A6331B"), Color.parseColor("#752110"))
    )
    private val pantsColorKeys = listOf("charcoal", "denim", "taupe", "olive", "clay")

    private val shoeColors = mapOf(
        "white" to TonePair(Color.parseColor("#F6F3EE"), Color.parseColor("#C9C3B9")),
        "black" to TonePair(Color.parseColor("#262522"), Color.parseColor("#141311")),
        "red" to TonePair(Color.parseColor("#C84B31"), Color.parseColor("#8F2D18")),
        "cobalt" to TonePair(Color.parseColor("#0051D5"), Color.parseColor("#003794")),
        "gold" to TonePair(Color.parseColor("#E0A100"), Color.parseColor("#A67500"))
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

    private data class DancerEntry(
        val id: String,
        val label: String,
        val avatar: BlendAvatarDto,
        val isHost: Boolean,
        val tier: String // "hype" | "gentle" | "sulk"
    )

    private fun hashString(str: String): Long {
        var h = 2166136261L
        for (ch in str) {
            h = h xor ch.code.toLong()
            h = (h * 16777619L) and 0xFFFFFFFFL
        }
        return h
    }

    fun createDeterministicAvatar(name: String, seedOffset: Int = 0): BlendAvatarDto {
        val h = hashString("${name.ifBlank { "Guest" }.lowercase()}:$seedOffset")
        fun <T> pick(list: List<T>, shift: Int): T = list[((h ushr shift) % list.size).toInt()]
        return BlendAvatarDto(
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
            shoeColor = pick(shoeColorKeys, 14)
        )
    }

    fun buildRenderKey(
        status: BlendLiveStatusDto?,
        fallbackRoomName: String,
        fallbackHostName: String,
        trackTitle: String,
        hasAlbumArt: Boolean
    ): String {
        val membersSig = status?.members?.take(7)?.joinToString("|") { m ->
            "${m.clientId}:${m.displayName}:${m.currentVote}:${m.isOnline}:${m.avatar}"
        }.orEmpty()
        return listOf(
            status?.roomName ?: fallbackRoomName,
            status?.hostName ?: fallbackHostName,
            status?.cheerCount ?: 0,
            status?.skipCount ?: 0,
            status?.skipThreshold ?: 1,
            status?.onlineCount ?: 1,
            trackTitle,
            hasAlbumArt,
            membersSig
        ).joinToString("#")
    }

    fun render(
        status: BlendLiveStatusDto?,
        fallbackRoomName: String,
        fallbackHostName: String,
        trackTitle: String,
        albumArt: Bitmap? = null,
        sizePx: Int = 640
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val s = sizePx / 640f

        canvas.save()
        canvas.scale(s, s)

        val roomName = status?.roomName?.takeIf { it.isNotBlank() } ?: fallbackRoomName.ifBlank { "Live Blend" }
        val hostName = status?.hostName?.takeIf { it.isNotBlank() } ?: fallbackHostName.ifBlank { "Host" }
        val cheerCount = status?.cheerCount ?: 0
        val skipCount = status?.skipCount ?: 0
        val skipThreshold = (status?.skipThreshold ?: 1).coerceAtLeast(1)

        // 1. Warm Parchment Background (matches web 3D Dance Floor card)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                320f, 180f, 460f,
                intArrayOf(Color.parseColor("#FCF9F4"), Color.parseColor("#F6F3EE"), Color.parseColor("#ECE6DC")),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, 640f, 640f, bgPaint)

        // Subtle inner frame border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.parseColor("#DED8CE")
        }
        canvas.drawRoundRect(RectF(12f, 12f, 628f, 628f), 28f, 28f, borderPaint)

        // 2. Top Header: Live dot + 3D Dance Floor + Room Title + Album Art Badge
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C84B31")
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
        val maxSubWidth = if (albumArt != null) 440f else 540f
        val roomLabel = TextUtils.ellipsize(
            "$roomName · Live Blend",
            subPaint,
            maxSubWidth,
            TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(roomLabel, 36f, 92f, subPaint)

        // Optional mini album cover badge in top-right corner
        if (albumArt != null && !albumArt.isRecycled) {
            val artRect = RectF(534f, 30f, 606f, 102f)
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(40, 28, 28, 25)
            }
            canvas.drawRoundRect(RectF(536f, 34f, 608f, 106f), 14f, 14f, shadowPaint)
            canvas.save()
            val clipPath = Path().apply { addRoundRect(artRect, 14f, 14f, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            val srcSize = min(albumArt.width, albumArt.height)
            val sx = (albumArt.width - srcSize) / 2
            val sy = (albumArt.height - srcSize) / 2
            canvas.drawBitmap(
                albumArt,
                android.graphics.Rect(sx, sy, sx + srcSize, sy + srcSize),
                artRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            canvas.restore()
            val artStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = Color.parseColor("#C8BFB3")
            }
            canvas.drawRoundRect(artRect, 14f, 14f, artStroke)
        }

        // Zone Labels above risers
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

        // 3. Draw the Three 3D Perspective Risers (exact proportions & palette from web)
        // Left: Cheer / Hype Riser (elevated terracotta blush)
        drawRiser(
            canvas = canvas,
            rect = RectF(32f, 356f, 252f, 444f),
            depth = 18f,
            topColorStart = Color.parseColor("#FDDBD4"),
            topColorEnd = Color.parseColor("#F4C4BA"),
            sideColor = Color.parseColor("#A6331B"),
            borderColor = Color.parseColor("#A6331B"),
            dashed = false,
            shadowColor = Color.argb(52, 166, 51, 27)
        )

        // Center: Gentle / Main Dance Floor (oat clay)
        drawRiser(
            canvas = canvas,
            rect = RectF(264f, 372f, 464f, 456f),
            depth = 14f,
            topColorStart = Color.parseColor("#F5F2EE"),
            topColorEnd = Color.parseColor("#EAE5DD"),
            sideColor = Color.parseColor("#C7BEB3"),
            borderColor = Color.parseColor("#8C716B"),
            dashed = false,
            shadowColor = Color.argb(38, 90, 74, 65)
        )

        // Right: Sulk Corner (lower, dashed border)
        drawRiser(
            canvas = canvas,
            rect = RectF(476f, 388f, 608f, 466f),
            depth = 10f,
            topColorStart = Color.parseColor("#E8E5E0"),
            topColorEnd = Color.parseColor("#DFDBD4"),
            sideColor = Color.parseColor("#C8C2B8"),
            borderColor = Color.parseColor("#8C716B"),
            dashed = true,
            shadowColor = Color.argb(28, 80, 70, 65)
        )

        // 4. Assemble Dancers (real members from Supabase + Host fallback)
        val dancers = buildDancers(status, hostName)
        val hypeDancers = dancers.filter { it.tier == "hype" }.take(3)
        val gentleDancers = dancers.filter { it.tier == "gentle" }.take(3)
        val sulkDancers = dancers.filter { it.tier == "sulk" }.take(2)

        drawTierDancers(
            canvas = canvas,
            dancers = hypeDancers,
            zoneLeft = 38f,
            zoneRight = 246f,
            footY = 408f,
            tier = "hype"
        )
        drawTierDancers(
            canvas = canvas,
            dancers = gentleDancers,
            zoneLeft = 270f,
            zoneRight = 458f,
            footY = 420f,
            tier = "gentle"
        )
        drawTierDancers(
            canvas = canvas,
            dancers = sulkDancers,
            zoneLeft = 480f,
            zoneRight = 604f,
            footY = 434f,
            tier = "sulk"
        )

        // 5. Bottom Live Vibe Bar (votes + crowd count + track title preview)
        val footerRect = RectF(28f, 520f, 612f, 610f)
        val footerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EFEAE1")
        }
        canvas.drawRoundRect(footerRect, 20f, 20f, footerBg)
        val footerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.parseColor("#DBD4C9")
        }
        canvas.drawRoundRect(footerRect, 20f, 20f, footerBorder)

        // Vote chips on top half of footer
        val onlineTotal = maxOf(dancers.size, status?.onlineCount ?: 1)
        drawPill(
            canvas = canvas,
            x = 42f,
            y = 532f,
            text = "Cheer · $cheerCount",
            bgColor = if (cheerCount > 0) Color.parseColor("#C84B31") else Color.parseColor("#E3DDD3"),
            textColor = if (cheerCount > 0) Color.WHITE else Color.parseColor("#4A443F")
        )
        drawPill(
            canvas = canvas,
            x = 186f,
            y = 532f,
            text = "Skip · $skipCount/$skipThreshold",
            bgColor = if (skipCount > 0) Color.parseColor("#31302D") else Color.parseColor("#E3DDD3"),
            textColor = if (skipCount > 0) Color.WHITE else Color.parseColor("#4A443F")
        )
        val crowdPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5F5751")
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("$onlineTotal on floor", 596f, 557f, crowdPaint)

        // Current song title along bottom strip
        val trackPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1C1C19")
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val cleanTrack = TextUtils.ellipsize(
            trackTitle.ifBlank { "Now Playing on ViMusic" },
            trackPaint,
            552f,
            TextUtils.TruncateAt.END
        ).toString()
        canvas.drawText(cleanTrack, 44f, 597f, trackPaint)

        canvas.restore()
        return bitmap
    }

    private fun buildDancers(status: BlendLiveStatusDto?, hostName: String): List<DancerEntry> {
        val result = mutableListOf<DancerEntry>()
        val members = status?.members.orEmpty()
        var hasHost = false

        // Prefer online members first, then recent members, up to 7 dancers
        val sorted = members.sortedWith(
            compareByDescending<BlendMemberDto> { it.isOnline }
                .thenByDescending { it.currentVote != null }
                .thenByDescending { it.isHost }
        )

        for ((index, member) in sorted.take(6).withIndex()) {
            if (member.isHost) hasHost = true
            val avatar = if (member.hasCustomAvatar) {
                member.avatar
            } else {
                createDeterministicAvatar(member.displayName, index + 1)
            }
            val tier = when (member.currentVote) {
                "cheer" -> "hype"
                "skip" -> "sulk"
                else -> when (avatar.vibe) {
                    "cheer" -> "hype"
                    "skip" -> "sulk"
                    else -> "gentle"
                }
            }
            result.add(
                DancerEntry(
                    id = member.clientId,
                    label = member.displayName.take(11),
                    avatar = avatar,
                    isHost = member.isHost,
                    tier = tier
                )
            )
        }

        if (!hasHost) {
            val hostAvatar = createDeterministicAvatar(hostName, 0)
            result.add(
                0,
                DancerEntry(
                    id = "host",
                    label = hostName.take(11),
                    avatar = hostAvatar,
                    isHost = true,
                    tier = "gentle"
                )
            )
        }
        return result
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
        shadowColor: Int
    ) {
        val radius = 22f

        // Soft drop shadow beneath extrusion
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shadowColor }
        canvas.drawRoundRect(
            RectF(rect.left + 4f, rect.top + depth + 8f, rect.right + 4f, rect.bottom + depth + 10f),
            radius,
            radius,
            shadowPaint
        )

        // 3D front extrusion
        val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sideColor }
        canvas.drawRoundRect(
            RectF(rect.left, rect.top + depth, rect.right, rect.bottom + depth),
            radius,
            radius,
            sidePaint
        )

        // Top surface gradient
        val topPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                topColorStart, topColorEnd, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, topPaint)

        // Top rim border
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = borderColor
            if (dashed) {
                pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f)
            }
        }
        canvas.drawRoundRect(rect, radius, radius, strokePaint)
    }

    private fun drawTierDancers(
        canvas: Canvas,
        dancers: List<DancerEntry>,
        zoneLeft: Float,
        zoneRight: Float,
        footY: Float,
        tier: String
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

            // Ground shadow
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (tier == "hype") Color.argb(56, 166, 51, 27) else Color.argb(46, 28, 28, 25)
            }
            val shadowRx = (if (tier == "hype") 24f else 29f) * avatarScale
            val shadowRy = 7.5f * avatarScale
            canvas.drawOval(
                RectF(cx - shadowRx, footY - shadowRy, cx + shadowRx, footY + shadowRy),
                shadowPaint
            )

            // Draw full 3D matte-clay avatar (viewBox 140x200, feet around y=182)
            val effectiveAvatar = when (tier) {
                "hype" -> dancer.avatar.copy(armPose = "hype", eyes = "happy")
                "sulk" -> dancer.avatar.copy(armPose = "relaxed", mouth = "smirk")
                else -> dancer.avatar
            }
            canvas.save()
            canvas.translate(cx - 70f * avatarScale, footY - 182f * avatarScale + liftY)
            canvas.scale(avatarScale, avatarScale)
            drawClayAvatar(canvas, effectiveAvatar)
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
                (slotWidth + 14f).coerceAtLeast(62f),
                TextUtils.TruncateAt.END
            ).toString()
            canvas.drawText(labelText, cx, 496f, namePaint)
        }
    }

    private fun drawPill(
        canvas: Canvas,
        x: Float,
        y: Float,
        text: String,
        bgColor: Int,
        textColor: Int
    ) {
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 17f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tw = textPaint.measureText(text)
        val rect = RectF(x, y, x + tw + 28f, y + 34f)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(rect, 17f, 17f, bg)
        canvas.drawText(text, x + 14f, y + 23f, textPaint)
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

    /**
     * Native Android Canvas port of `renderAvatarRigInner` from `blend-web/public/avatar.js`
     * using the exact 140x200 coordinate space.
     */
    private fun drawClayAvatar(canvas: Canvas, avatar: BlendAvatarDto) {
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

        // 1. Back Hair
        if (avatar.hairStyle == "long") {
            val path = Path().apply {
                moveTo(40f, 36f)
                cubicTo(33f, 52f, 32f, 78f, 38f, 92f)
                lineTo(102f, 92f)
                cubicTo(108f, 78f, 107f, 52f, 100f, 36f)
                close()
            }
            canvas.drawPath(path, hairPaint)
        } else if (avatar.hairStyle == "wavy") {
            val path = Path().apply {
                moveTo(42f, 34f)
                cubicTo(36f, 48f, 36f, 66f, 42f, 74f)
                lineTo(98f, 74f)
                cubicTo(104f, 66f, 104f, 48f, 98f, 34f)
                close()
            }
            canvas.drawPath(path, hairPaint)
        }

        // 2. Legs
        val legWidth = when (avatar.pantsStyle) {
            "cargo" -> 18f
            "slim" -> 13f
            else -> 16f
        }
        val legL = 50f + (16f - legWidth) / 2f
        val legR = 74f + (16f - legWidth) / 2f
        if (avatar.pantsStyle == "shorts") {
            canvas.drawRoundRect(RectF(49f, 130f, 67f, 152f), 7f, 7f, pantsPaint)
            canvas.drawRoundRect(RectF(73f, 130f, 91f, 152f), 7f, 7f, pantsPaint)
            canvas.drawRoundRect(RectF(52f, 148f, 64f, 172f), 6f, 6f, skinPaint)
            canvas.drawRoundRect(RectF(76f, 148f, 88f, 172f), 6f, 6f, skinPaint)
        } else {
            canvas.drawRoundRect(RectF(legL, 130f, legL + legWidth, 172f), 7f, 7f, pantsPaint)
            canvas.drawRoundRect(RectF(legR, 130f, legR + legWidth, 172f), 7f, 7f, pantsPaint)
            if (avatar.pantsStyle == "cargo") {
                val pocketPaint = solidPaint(pants.shadow)
                canvas.drawRoundRect(RectF(legL - 2f, 144f, legL + 4f, 154f), 2f, 2f, pocketPaint)
                canvas.drawRoundRect(RectF(legR + legWidth - 4f, 144f, legR + legWidth + 2f, 154f), 2f, 2f, pocketPaint)
            }
        }

        // 3. Shoes
        when (avatar.shoeStyle) {
            "boots" -> {
                canvas.drawRoundRect(RectF(46f, 164f, 68f, 182f), 6f, 6f, shoePaint)
                canvas.drawRoundRect(RectF(72f, 164f, 94f, 182f), 6f, 6f, shoePaint)
                val sole = solidPaint(Color.parseColor("#1C1C19"))
                canvas.drawRoundRect(RectF(45f, 178f, 69f, 183f), 2.5f, 2.5f, sole)
                canvas.drawRoundRect(RectF(71f, 178f, 95f, 183f), 2.5f, 2.5f, sole)
            }
            "hightops" -> {
                canvas.drawRoundRect(RectF(47f, 165f, 68f, 181f), 6f, 6f, shoePaint)
                canvas.drawRoundRect(RectF(72f, 165f, 93f, 181f), 6f, 6f, shoePaint)
                val sole = solidPaint(Color.parseColor("#F6F3EE"))
                canvas.drawRoundRect(RectF(46f, 177f, 69f, 182f), 2.5f, 2.5f, sole)
                canvas.drawRoundRect(RectF(71f, 177f, 94f, 182f), 2.5f, 2.5f, sole)
            }
            "slides" -> {
                canvas.drawRoundRect(RectF(48f, 169f, 66f, 180f), 5f, 5f, skinPaint)
                canvas.drawRoundRect(RectF(74f, 169f, 92f, 180f), 5f, 5f, skinPaint)
                canvas.drawRoundRect(RectF(46f, 171f, 68f, 178f), 3.5f, 3.5f, shoePaint)
                canvas.drawRoundRect(RectF(72f, 171f, 94f, 178f), 3.5f, 3.5f, shoePaint)
            }
            else -> {
                canvas.drawRoundRect(RectF(46f, 169f, 68f, 182f), 6f, 6f, shoePaint)
                canvas.drawRoundRect(RectF(72f, 169f, 94f, 182f), 6f, 6f, shoePaint)
                val sole = solidPaint(Color.parseColor("#E5E2DD"))
                canvas.drawRoundRect(RectF(45f, 178f, 69f, 182f), 2f, 2f, sole)
                canvas.drawRoundRect(RectF(71f, 178f, 95f, 182f), 2f, 2f, sole)
            }
        }

        // 4. Torso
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

        // 5. Arms
        val sleevePaint = if (avatar.sleeve == "long") topPaint else skinPaint
        fun drawArmRect(x: Float, y: Float, rot: Float, pivotX: Float, pivotY: Float, cuffY: Float) {
            canvas.save()
            canvas.rotate(rot, pivotX, pivotY)
            canvas.drawRoundRect(RectF(x, y, x + 14f, y + 42f), 7f, 7f, sleevePaint)
            if (avatar.sleeve == "short") {
                canvas.drawRoundRect(RectF(x - 1f, cuffY - 2f, x + 15f, cuffY + 14f), 7f, 7f, topPaint)
            } else if (avatar.sleeve == "rolled") {
                canvas.drawRoundRect(RectF(x - 1f, cuffY - 2f, x + 15f, cuffY + 22f), 7f, 7f, topPaint)
            }
            canvas.restore()
        }

        when (avatar.armPose) {
            "wave" -> {
                drawArmRect(31f, 84f, 14f, 38f, 90f, 84f)
                canvas.drawCircle(31f, 126f, 7f, skinPaint)
                drawArmRect(97f, 48f, 28f, 104f, 84f, 74f)
                canvas.drawCircle(115f, 50f, 7f, skinPaint)
            }
            "hype" -> {
                drawArmRect(28f, 48f, -28f, 35f, 84f, 74f)
                canvas.drawCircle(24f, 50f, 7f, skinPaint)
                drawArmRect(98f, 48f, 28f, 105f, 84f, 74f)
                canvas.drawCircle(116f, 50f, 7f, skinPaint)
            }
            "hips" -> {
                val armStroke = strokePaint(if (avatar.sleeve == "long") top.hex else skin.hex, 13f)
                val leftHip = Path().apply {
                    moveTo(44f, 86f)
                    cubicTo(26f, 92f, 26f, 112f, 46f, 118f)
                }
                val rightHip = Path().apply {
                    moveTo(96f, 86f)
                    cubicTo(114f, 92f, 114f, 112f, 94f, 118f)
                }
                canvas.drawPath(leftHip, armStroke)
                canvas.drawPath(rightHip, armStroke)
                canvas.drawCircle(46f, 118f, 6.5f, skinPaint)
                canvas.drawCircle(94f, 118f, 6.5f, skinPaint)
            }
            else -> {
                drawArmRect(31f, 84f, 12f, 38f, 90f, 84f)
                canvas.drawCircle(32f, 126f, 7f, skinPaint)
                drawArmRect(95f, 84f, -12f, 102f, 90f, 84f)
                canvas.drawCircle(108f, 126f, 7f, skinPaint)
            }
        }

        // 6. Neck, Ears & Head
        canvas.drawRoundRect(RectF(63f, 68f, 77f, 82f), 5f, 5f, solidPaint(skin.shadow))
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
            headCorner,
            headCorner,
            skinPaint
        )

        // Blush cheeks
        val blush = solidPaint(Color.parseColor("#E67A6B")).apply { alpha = 76 }
        canvas.drawOval(RectF(49f, 54.8f, 57f, 59.2f), blush)
        canvas.drawOval(RectF(83f, 54.8f, 91f, 59.2f), blush)

        // Eyebrows
        val brow = strokePaint(Color.parseColor("#3E2A20"), 2.4f)
        canvas.drawLine(56f, 42f, 64f, 41.5f, brow)
        canvas.drawLine(76f, 41.5f, 84f, 42f, brow)

        // Eyes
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

        // Nose
        canvas.drawOval(RectF(67f, 52.6f, 73f, 57.4f), solidPaint(skin.shadow))

        // Mouth
        val mouthStroke = strokePaint(Color.parseColor("#6B3B24"), 2.2f)
        when (avatar.mouth) {
            "grin" -> {
                val p = Path().apply {
                    moveTo(62f, 62f)
                    quadTo(70f, 70f, 78f, 62f)
                    close()
                }
                canvas.drawPath(p, whiteFill)
                canvas.drawPath(p, strokePaint(Color.parseColor("#6B3B24"), 1.8f))
            }
            "smirk" -> {
                canvas.drawPath(Path().apply { moveTo(64f, 64f); quadTo(72f, 65f, 78f, 61f) }, mouthStroke)
            }
            "oface" -> {
                canvas.drawOval(RectF(66.5f, 60.5f, 73.5f, 69.5f), solidPaint(Color.parseColor("#6B3B24")))
            }
            "beard" -> {
                val beardPath = Path().apply {
                    moveTo(48f, 56f)
                    cubicTo(48f, 76f, 92f, 76f, 92f, 56f)
                    cubicTo(86f, 64f, 54f, 64f, 48f, 56f)
                    close()
                }
                val bp = Paint(hairPaint).apply { alpha = 230 }
                canvas.drawPath(beardPath, bp)
                canvas.drawPath(
                    Path().apply { moveTo(64f, 63f); quadTo(70f, 67f, 76f, 63f) },
                    strokePaint(Color.parseColor("#FCE0CE"), 2f)
                )
            }
            else -> {
                canvas.drawPath(Path().apply { moveTo(63f, 63f); quadTo(70f, 68f, 77f, 63f) }, mouthStroke)
            }
        }

        // 7. Front Hair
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
                    moveTo(45f, 38f)
                    lineTo(51f, 17f)
                    lineTo(61f, 25f)
                    lineTo(70f, 12f)
                    lineTo(79f, 25f)
                    lineTo(89f, 17f)
                    lineTo(95f, 38f)
                    cubicTo(85f, 31f, 55f, 31f, 45f, 38f)
                    close()
                }
                canvas.drawPath(p, hairPaint)
            }
            "beanie" -> {
                val p = Path().apply {
                    moveTo(43f, 38f)
                    cubicTo(44f, 14f, 96f, 14f, 97f, 38f)
                    close()
                }
                canvas.drawPath(p, hairPaint)
                canvas.drawRoundRect(RectF(41f, 31f, 99f, 40f), 4.5f, 4.5f, solidPaint(hair.shadow))
            }
            "cap" -> {
                val p = Path().apply {
                    moveTo(44f, 36f)
                    cubicTo(45f, 15f, 95f, 15f, 96f, 36f)
                    close()
                }
                canvas.drawPath(p, hairPaint)
                val brim = Path().apply {
                    moveTo(42f, 34f)
                    lineTo(103f, 34f)
                    cubicTo(106f, 34f, 106f, 39f, 96f, 39f)
                    lineTo(42f, 38f)
                    close()
                }
                canvas.drawPath(brim, solidPaint(hair.shadow))
            }
        }
    }
}
